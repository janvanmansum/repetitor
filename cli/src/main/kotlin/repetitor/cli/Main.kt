/*
 * Copyright (C) 2026 Jan van Mansum
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package repetitor.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.core.subcommands
import kotlin.system.exitProcess
import repetitor.core.RepetitorException
import repetitor.core.config.Settings

fun main(args: Array<String>) {
    commandLine = (listOf("repetitor") + args.map(::shellQuote)).joinToString(" ")
    val command = RepetitorCommand().subcommands(InfoCommand(), RenderCommand(), InitCommand(), ConfigCommand())
    try {
        /* parse and run the command */
        command.parse(args)
    } catch (e: CliktError) {
        command.echoFormattedHelp(e)
        exitProcess(e.statusCode)
    } catch (e: RepetitorException) {
        System.err.println(errorText(e.message.orEmpty()))
        exitProcess(1)
    }
}

class RepetitorCommand : CliktCommand(name = "repetitor") {
    override fun help(context: Context) = "Makes practice tracks for every voice of a choir piece from a MuseScore 4 score."

    /** Every command needs settings.yml, except the one that makes it. */
    override fun run() {
        if (currentContext.invokedSubcommand !is ConfigCommand) Settings.load()
    }
}

/** An error in a settings file already starts with "Error in". */
internal fun errorText(message: String) = if (message.startsWith("Error in ")) message else "Error: $message"

/** The version from the jar's manifest; "dev" when run from the IDE. */
internal val VERSION: String = RepetitorCommand::class.java.`package`?.implementationVersion ?: "dev"

/** The command as typed, for the comments in the render.yml. */
internal var commandLine = "repetitor"

private fun shellQuote(arg: String): String =
    if (arg.isNotEmpty() && arg.all { it.isLetterOrDigit() || it in "-_./=,:+@%~" }) arg else "'" + arg.replace("'", "'\\''") + "'"
