package repetitor.core

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonPropertyOrder
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.fasterxml.jackson.module.kotlin.readValue
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.name

/** Levels in dB, relative to the mix saved in the score. Null means "not set here". */
data class MixConfig(
    /** Gain of the voice the practice file is for. */
    val focusDb: Double? = null,
    /** Gain of the other voices. */
    val otherVoicesDb: Double? = null,
    /** Gain of the parts that are not voices (piano, wood blocks, ...). */
    val accompanimentDb: Double? = null,
    /** 0.0 = no panning; 1.0 = focus voice fully left, other voices fully right. */
    val pan: Double? = null,
    /** Gain of the beat track that repetitor adds (see [BeatConfig]). */
    val beatDb: Double? = null,
    /** Gain of the piano that plays along with the practised voice (see [PianoConfig]). */
    val pianoDb: Double? = null,
) {
    fun overriddenBy(other: MixConfig?): MixConfig = if (other == null) this else MixConfig(
        focusDb = other.focusDb ?: focusDb,
        otherVoicesDb = other.otherVoicesDb ?: otherVoicesDb,
        accompanimentDb = other.accompanimentDb ?: accompanimentDb,
        pan = other.pan ?: pan,
        beatDb = other.beatDb ?: beatDb,
        pianoDb = other.pianoDb ?: pianoDb,
    )
}

/**
 * How repetitor changes the dynamics, so that the practised voice is not drowned out. Null means "not set here";
 * every setting is off when not set anywhere. See [DynamicsSettings].
 */
data class DynamicsConfig(
    /** "p-f": softer and louder markings are moved to these levels. */
    val range: String? = null,
    /** In the file of a voice: "written", "follow" (the other voices get its dynamics) or "cap" (never louder than it). */
    val others: String? = null,
    /** With others: cap, how many levels the other voices may be louder than the practised voice. */
    val capLevels: Int? = null,
    /** "written" or "steady" (the play-along piano always mf). */
    val piano: String? = null,
    /** The file with all voices (and the minus-one files): "written", or "same" to apply the range there too. */
    val tutti: String? = null,
) {
    fun overriddenBy(other: DynamicsConfig?): DynamicsConfig = if (other == null) this else DynamicsConfig(
        range = other.range ?: range,
        others = other.others ?: others,
        capLevels = other.capLevels ?: capLevels,
        piano = other.piano ?: piano,
        tutti = other.tutti ?: tutti,
    )

    fun settings(): DynamicsSettings = DynamicsSettings(
        range = DynamicsSettings.parseRange(range),
        others = DynamicsSettings.parseEnum("dynamics others", others, OthersDynamics.WRITTEN),
        capLevels = (capLevels ?: 0).also { if (it < 0) throw RepetitorException("dynamics capLevels must be 0 or more") },
        piano = DynamicsSettings.parseEnum("dynamics piano", piano, PianoDynamics.WRITTEN),
        tutti = DynamicsSettings.parseEnum("dynamics tutti", tutti, TuttiDynamics.WRITTEN),
    )
}

/** A piano that plays along with the voice a practice file is for; see [PianoTrack]. */
data class PianoConfig(
    val enabled: Boolean? = null,
) {
    fun overriddenBy(other: PianoConfig?): PianoConfig = if (other == null) this else PianoConfig(
        enabled = other.enabled ?: enabled,
    )
}

/** The beat track that repetitor can add to a score; see [BeatTrack]. */
data class BeatConfig(
    /** Add a beat track. It is not added when the score already has a wood block part that is not skipped. */
    val enabled: Boolean? = null,
    /** Time signature -> grouping of the beats, e.g. "7/8": "3+2+2". */
    val groups: Map<String, String> = emptyMap(),
) {
    fun overriddenBy(other: BeatConfig?): BeatConfig = if (other == null) this else BeatConfig(
        enabled = other.enabled ?: enabled,
        groups = groups + other.groups,
    )
}

/**
 * A section of the choir: the voices (part names) that sing in it, and its size. Only the ratio of the sizes counts,
 * so it can be the number of singers or a percentage. A section with several voices (e.g. Soprano and
 * Mezzo-soprano) is shared out among them, so a split does not make the section louder.
 */
data class SectionConfig(
    val size: Double? = null,
    val voices: List<String> = emptyList(),
)

/** Levels with every value filled in. */
data class Levels(val focusDb: Double, val otherVoicesDb: Double, val accompanimentDb: Double, val pan: Double, val beatDb: Double, val pianoDb: Double)

/**
 * Settings for a score, read from layers that override each other in this order: built-in defaults, the defaults
 * for every score ([defaultsPath]), the file next to the score (Name.repetitor.yml), and command-line options.
 * Settings of repetitor itself (MuseScore, directories) are in [Settings].
 */
@JsonPropertyOrder("voices", "labels", "sections", "sounds", "scoreSounds", "skip", "mix", "dynamics", "piano", "beat", "soundProfile", "bitrate")
data class Config(
    /** "MuseScore Basic" or "Muse Sounds"; the score's own profile when not set. */
    val soundProfile: String? = null,
    /** MP3 bitrate in kbps; MuseScore's default (128) when not set. */
    val bitrate: Int? = null,
    val mix: MixConfig? = null,
    /** Part name -> label used in the file name, e.g. "Soprano" -> "S1". */
    val labels: Map<String, String> = emptyMap(),
    /** Names of the parts that get a practice file; when not set, every part with a voice instrument. */
    val voices: List<String>? = null,
    /** Names of the parts that are muted in every file. */
    val skip: List<String> = emptyList(),
    val beat: BeatConfig? = null,
    val piano: PianoConfig? = null,
    /** Part name -> sound ("Voice Oohs", a number 0-127, or "score" for the sound chosen in the score). */
    val sounds: Map<String, String> = emptyMap(),
    /** Use the sounds chosen in the score and ignore [sounds]. */
    val scoreSounds: Boolean? = null,
    val dynamics: DynamicsConfig? = null,
    /** Section name -> section. Every voice must be in exactly one section. Replaced as a whole by a later layer. */
    val sections: Map<String, SectionConfig>? = null,
) {
    fun overriddenBy(other: Config?): Config = if (other == null) this else Config(
        soundProfile = other.soundProfile ?: soundProfile,
        bitrate = other.bitrate ?: bitrate,
        mix = (mix ?: MixConfig()).overriddenBy(other.mix),
        labels = labels + other.labels,
        voices = other.voices ?: voices,
        skip = (skip + other.skip).distinct(),
        beat = (beat ?: BeatConfig()).overriddenBy(other.beat),
        piano = (piano ?: PianoConfig()).overriddenBy(other.piano),
        sounds = sounds + other.sounds,
        scoreSounds = other.scoreSounds ?: scoreSounds,
        dynamics = (dynamics ?: DynamicsConfig()).overriddenBy(other.dynamics),
        sections = other.sections ?: sections,
    )

    @get:JsonIgnore
    val beatEnabled: Boolean get() = beat?.enabled ?: false
    @get:JsonIgnore
    val pianoEnabled: Boolean get() = piano?.enabled ?: false

    @get:JsonIgnore
    val levels: Levels
        get() {
            val m = DEFAULT_MIX.overriddenBy(mix)
            return Levels(m.focusDb!!, m.otherVoicesDb!!, m.accompanimentDb!!, m.pan!!, m.beatDb!!, m.pianoDb!!)
        }

    companion object {
        /**
         * The old Python version used MIDI volumes 127 / 50 / 110 (out of 127) for part / other voices / piano.
         * As a MIDI volume of v sounds about 40*log10(v/127) dB, that is about 0 / -16 / -3 dB.
         */
        val DEFAULT_MIX = MixConfig(focusDb = 0.0, otherVoicesDb = -16.0, accompanimentDb = -3.0, pan = 0.0, beatDb = -3.0, pianoDb = -6.0)

        val DEFAULT_LABELS = mapOf(
            "Soprano" to "S1",
            "Mezzo-soprano" to "S2",
            "Alto" to "A",
            "Alto 1" to "A1",
            "Alto 2" to "A2",
            "Tenor" to "T",
            "Tenor 1" to "T1",
            "Tenor 2" to "T2",
            "Baritone" to "Bar",
            "Bass" to "B",
        )

        /** As in the old Python version: "oohs" for the women's voices, "aahs" for the men's. */
        val DEFAULT_SOUNDS = mapOf(
            "Soprano" to "Voice Oohs",
            "Mezzo-soprano" to "Voice Oohs",
            "Alto" to "Voice Oohs",
            "Alto 1" to "Voice Oohs",
            "Alto 2" to "Voice Oohs",
            "Tenor" to "Choir Aahs",
            "Tenor 1" to "Choir Aahs",
            "Tenor 2" to "Choir Aahs",
            "Baritone" to "Choir Aahs",
            "Bass" to "Choir Aahs",
        )

        /** All sections the same size, so by default only a split section is corrected. */
        val DEFAULT_SECTIONS = linkedMapOf(
            "sopranos" to SectionConfig(1.0, listOf("Soprano", "Soprano 1", "Soprano 2", "Soprano 3", "Soprano 4", "Mezzo-soprano")),
            "altos" to SectionConfig(1.0, listOf("Alto", "Alto 1", "Alto 2", "Contralto")),
            "tenors" to SectionConfig(1.0, listOf("Tenor", "Tenor 1", "Tenor 2")),
            "basses" to SectionConfig(1.0, listOf("Baritone", "Bass", "Bass 1", "Bass 2")),
        )

        val DEFAULTS = Config(mix = DEFAULT_MIX, labels = DEFAULT_LABELS, sounds = DEFAULT_SOUNDS, sections = DEFAULT_SECTIONS)

        private val yaml = ObjectMapper(YAMLFactory())
            .registerModule(KotlinModule.Builder().enable(KotlinFeature.NullIsSameAsDefault).build())

        fun load(path: Path): Config? {
            if (!Files.isRegularFile(path)) return null
            return try {
                yaml.readValue<Config>(path.toFile()) // an empty file reads as null
            } catch (e: Exception) {
                throw RepetitorException("Error in $path: ${e.message?.lineSequence()?.first()}", e)
            }
        }

        /** The directory with settings.yml and score-defaults.yml. */
        fun configDir(): Path {
            val home = System.getProperty("user.home")
            val os = System.getProperty("os.name").lowercase()
            return when {
                os.contains("win") -> Path(System.getenv("APPDATA") ?: home, "repetitor")
                os.contains("mac") -> Path(home, "Library", "Application Support", "repetitor")
                else -> Path(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "repetitor")
            }
        }

        /** The defaults for every score; the place `config --init` writes to. */
        fun defaultsPath(): Path = configDir().resolve("score-defaults.yml")

        /** The file of the defaults under its old name, from before settings.yml existed. */
        fun legacyDefaultsPath(): Path = configDir().resolve("config.yml")

        /** The defaults file that is read: [defaultsPath], or the old config.yml as long as that is not renamed. */
        fun defaultsFile(): Path = defaultsPath().takeIf { Files.exists(it) || !Files.exists(legacyDefaultsPath()) } ?: legacyDefaultsPath()

        /** Stuk.mscz -> Stuk.repetitor.yml in the same directory. */
        fun scoreConfigPath(score: Path): Path = score.resolveSibling(score.name.removeSuffix(".mscz") + ".repetitor.yml")

        fun forScore(score: Path): Config =
            DEFAULTS.overriddenBy(load(defaultsFile())).overriddenBy(load(scoreConfigPath(score)))
    }
}
