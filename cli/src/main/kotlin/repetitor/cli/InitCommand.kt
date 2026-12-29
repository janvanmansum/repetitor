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
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import java.nio.file.Files
import kotlin.io.path.exists
import repetitor.core.RepetitorException
import repetitor.core.config.ConfigFiles
import repetitor.core.planning.ScoreConfigFile
import repetitor.core.score.Score

class InitCommand : CliktCommand(name = "init") {
    override fun help(context: Context) = "Write a settings file next to the score (Name.repetitor.yml) with the parts found."
    private val scorePath by argument("SCORE").path(mustExist = true, canBeDir = false)
    private val force by option("-f", "--force", help = "Overwrite an existing settings file; what is in it is lost").flag()

    override fun run() {
        val target = ConfigFiles.scoreConfigPath(scorePath)
        if (target.exists() && !force) throw RepetitorException("$target already exists; use --force to overwrite it")
        val text = ScoreConfigFile.text(Score.open(scorePath), ConfigFiles.forAnyScore()) // not from an existing file: --force starts afresh
        Files.writeString(target, text)
        echo("Wrote $target")
    }
}
