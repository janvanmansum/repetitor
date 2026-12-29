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
package repetitor.core.planning

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.KotlinModule
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.nodes.MappingNode
import org.yaml.snakeyaml.nodes.Node
import org.yaml.snakeyaml.nodes.NodeTuple
import org.yaml.snakeyaml.nodes.ScalarNode
import org.yaml.snakeyaml.nodes.SequenceNode
import org.yaml.snakeyaml.nodes.Tag
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.SectionConfig
import repetitor.core.config.YamlDocument
import repetitor.core.config.YamlDocument.Companion.mapping
import repetitor.core.config.YamlDocument.Companion.plain
import repetitor.core.config.YamlDocument.Companion.quoted
import repetitor.core.config.YamlDocument.Companion.sequence
import repetitor.core.config.sizeText
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.Sound

/** The settings file that `repetitor init` writes next to a score (see [ConfigFiles.scoreConfigPath]). */
object ScoreConfigFile {
    private const val CURRENT = "These are the current values; uncomment to change them for this score only."
    private val json = ObjectMapper().registerModule(KotlinModule.Builder().build())

    /**
     * The text of the file for [score]. What is specific to the score is written out; the values of [config] that
     * hold for every score are comments, so that a later change of the defaults still counts.
     */
    fun text(score: Score, config: Config): String {
        val planner = PracticeFilePlanner(config)
        val voices = planner.voices(score)
        val others = score.parts.filter { planner.role(it) != Role.VOICE }
        val withSound = score.parts.filter { planner.role(it) == Role.VOICE || planner.role(it) == Role.ACCOMPANIMENT }
        val withoutLabel = voices.filter { planner.label(it) == null }
        val (sections, complete) = planner.sectionsForInit(score)

        return YamlDocument().apply {
            comment("repetitor settings for ${score.path.fileName}. These override ${ConfigFiles.defaultsPath()}.")
            entry("voices", sequence(voices.map { quoted(it.name) }), "Parts that get their own practice file.")
            entry(
                "labels", quoted(voices.associate { it.name to (planner.label(it) ?: it.name) }),
                listOfNotNull(
                    "Label per voice, used in the file names. Labels must be unique.",
                    "Not in the settings yet, so the name is used; choose a label: ${withoutLabel.joinToString { it.name }}"
                        .takeIf { withoutLabel.isNotEmpty() }
                ).joinToString("\n")
            )
            entry(
                "sections", sections(sections), """
                Sections of the choir: the voices in each and its size (only the ratio of the sizes counts). A section
                with several voices is shared out among them. Every voice must be in exactly one section.
                ${if (complete) CURRENT else "Some voices were in no section; each got a section of its own below. Check the sizes."}
            """.trimIndent(), commentedOut = complete
            )
            val instruments = quoted(withSound.associate { it.name to (planner.sound(it)?.name ?: Sound.FROM_SCORE) })
            entry(
                "sound", mapping(
                    listOf(
                        NodeTuple(plain("font"), plain(config.soundFontName)),
                        NodeTuple(plain("instruments"), instruments),
                    )
                ), """
                The sound. font: the SoundFont for every file: "MS Basic", which comes with MuseScore, or the file name
                without .sf2 or .sf3 of one in MuseScore's SoundFonts directory.
                instruments: the sound of each part: a General MIDI name ("Voice Oohs", "Choir Aahs", ...), a number from
                0 to 127, or fromScore for the sound chosen in the score. "instruments: fromScore" does that for all parts.
                Note: the numbers start at 0. If you look one up in a list that starts at 1, subtract 1 (Cello: 43 -> 42).
                $CURRENT
            """.trimIndent(), commentedOut = true
            )
            entry(
                "skip", sequence(emptyList()),
                "Parts to mute in every file. Other parts: ${others.joinToString { it.name }.ifEmpty { "none" }}"
            )
            comment(
                """
                Fragments: parts of the score that get files of their own, e.g. a difficult passage or a song from a
                medley. 'wholeScore: no' leaves out the files of the whole score. Example:
                wholeScore: yes
                fragments:
                  - name: "Song_1"          # in the file names; here Name-Song_1-S1.mp3
                    startMeasure: 1
                    endMeasure: 16
                    endBeforeBeat: 4        # beat 4 is the pickup of the next song
                    leadInMeasures: 1       # also: speeds, leadOutMeasures, fillIncompleteMeasures
                  - name: "Song_2"
                    startMeasure: 16
                    startBeat: 4
                    heldNotesAtStart: omit  # omit | play: notes that still sound from before the start
                    onlyFor: [S1, TUTTI]    # only these files; without it: every voice and the tutti file
                    part:                   # and tutti: as above, only what is different
                      speeds: [100%, 75%]
                    overrides:              # voices that start or end elsewhere, or are not in it
                      - voices: [basses]    # sections, labels or names of parts
                        startMeasure: 17    # also: startBeat, endMeasure, endBeforeBeat, heldNotesAtStart
                      - voices: [A2]
                        skip: yes           # silent, and no file
                      - voices: [S1, S2]    # sing the same here: one file, Name-Song_2-S.mp3
                        togetherAs:
                          label: S
                          notesFrom: [S1]   # play only these notes; without it: those of all the voices
            """.trimIndent()
            )
            fileSettings(config).forEachIndexed { i, entry ->
                entry(
                    entry, """
                    The part files, the tutti file and the beat track. These are the current values; uncomment to
                    change them for this score only.
                """.trimIndent().takeIf { i == 0 }, commentedOut = true
                )
            }
        }.toString()
    }

    private fun sections(sections: Map<String, SectionConfig>): Node = mapping(sections.map { (name, section) ->
        NodeTuple(
            plain(name), mapping(
                listOf(
                    NodeTuple(plain("size"), (section.size ?: 1.0).let { plain(sizeText(it), if (it == Math.floor(it)) Tag.INT else Tag.FLOAT) }),
                    NodeTuple(plain("voices"), sequence(section.voices.map(::quoted))),
                )
            )
        )
    })

    /** part:, tutti: and beat: with their comments from the resource score-defaults.yml, and the values of [config]. */
    private fun fileSettings(config: Config): List<NodeTuple> {
        val values = json.valueToTree<JsonNode>(config)
        return YamlDocument.read(ConfigFiles.DEFAULTS_TEXT).value
            .filter { (it.keyNode as ScalarNode).value in listOf("part", "tutti", "beat") }
            .map { entry ->
                entry.keyNode.blockComments = null // what is above it in the resource
                withValue(entry, values)
            }
    }

    /** [entry] with its value from [parent], or as it is when that has none. */
    private fun withValue(entry: NodeTuple, parent: JsonNode): NodeTuple {
        val key = entry.keyNode as ScalarNode
        val old = entry.valueNode
        val value = parent.get(key.value)?.takeUnless { it.isNull || it.isEmpty && it.isContainerNode } ?: return entry
        if (old is MappingNode && old.value.isNotEmpty()) {
            old.value = missing(old, value) + old.value.map { withValue(it, value) }
            return entry
        }
        if (old is SequenceNode && value.isArray) {
            return NodeTuple(key, SequenceNode(Tag.SEQ, value.map(::scalar), old.flowStyle).also { it.inLineComments = old.inLineComments })
        }
        val comments = old.inLineComments ?: key.inLineComments
        val new = if (value.isObject) quoted(value.properties().associate { it.key to it.value.asText() }) else scalar(value)
        key.inLineComments = comments.takeIf { value.isObject } // "groups: # comment", with the mapping below it
        new.inLineComments = comments.takeIf { !value.isObject }
        return NodeTuple(key, new)
    }

    /** What is set in [value] but is not in [node], such as speeds: that is not in the resource. */
    private fun missing(node: MappingNode, value: JsonNode): List<NodeTuple> {
        val present = node.value.map { (it.keyNode as ScalarNode).value }
        return value.properties().filter { it.key !in present && !it.value.isNull }.map { (key, setting) ->
            NodeTuple(
                plain(key),
                if (setting.isArray) SequenceNode(Tag.SEQ, setting.map(::scalar), DumperOptions.FlowStyle.FLOW) else scalar(setting)
            )
        }
    }

    private fun scalar(value: JsonNode): Node = when {
        value.isBoolean -> plain(if (value.booleanValue()) "yes" else "no", Tag.BOOL)
        value.isIntegralNumber -> plain(value.asText(), Tag.INT)
        value.isNumber -> plain(value.asText(), Tag.FLOAT)
        else -> plain(value.asText())
    }
}
