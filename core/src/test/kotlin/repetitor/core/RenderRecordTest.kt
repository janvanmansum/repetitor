package repetitor.core

import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.time.OffsetDateTime
import kotlin.io.path.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RenderRecordTest {
    private val dir = Files.createTempDirectory("repetitor-test")
    private val scorePath = testScore(dir)
    private val score = Score.open(scorePath)
    private val history = dir.resolve("history")

    @AfterTest
    fun cleanUp() { dir.toFile().deleteRecursively() }

    private fun header(at: String = "2026-12-16T21:30:05+01:00") =
        RenderRecord.Header(OffsetDateTime.parse(at), "repetitor render Stuk.mscz", "test", Path("/opt/mscore"), dir, listOf(dir.resolve("Stuk-S1.mp3")))

    private fun text(config: Config, at: String = "2026-12-16T21:30:05+01:00") =
        RenderRecord.text(scorePath, RenderRecord.settingsUsed(config, score), header(at))

    @Test
    fun `render yml read as the score's settings gives the same settings`() {
        val config = Config.DEFAULTS.overriddenBy(Config(
            part = PartFileConfig(mix = MixConfig(pan = 0.6), dynamics = DynamicsConfig(others = "cap"), beat = true),
            tutti = TuttiFileConfig(dynamics = TuttiDynamicsConfig(range = "p-f")),
            bitrate = 192,
        ))
        val used = RenderRecord.settingsUsed(config, score)
        val file = dir.resolve("copy.yml")
        Files.writeString(file, RenderRecord.text(scorePath, used, header()))
        val reread = Config.load(file)!!
        assertEquals(used, reread)
        assertEquals(used, RenderRecord.settingsUsed(Config.DEFAULTS.overriddenBy(reread), score), "renamed, it renders the same")
    }

    @Test
    fun `only the parts of the score are in it`() {
        val used = RenderRecord.settingsUsed(Config.DEFAULTS, score)
        assertEquals(listOf("Soprano", "Alto"), used.voices)
        assertEquals(setOf("Soprano", "Alto"), used.labels.keys)
        assertEquals(setOf("sopranos", "altos"), used.sections!!.keys)
        assertTrue(used.sounds.keys.all { name -> score.parts.any { it.name == name } })
    }

    @Test
    fun `an earlier render with other settings goes to the history, named after its render time`() {
        assertNull(RenderRecord.write(scorePath, text(Config.DEFAULTS), history))
        val archived = RenderRecord.write(scorePath, text(Config.DEFAULTS.overriddenBy(Config(bitrate = 192)), "2026-12-17T10:00:00+01:00"), history)
        assertEquals("${score.baseName}-2026-12-16_213005.render.yml", archived!!.name)
        assertEquals(history, archived.parent)
        assertTrue(RenderRecord.path(scorePath).readText().contains("2026-12-17T10:00"))
    }

    @Test
    fun `the same settings again are not put in the history`() {
        RenderRecord.write(scorePath, text(Config.DEFAULTS), history)
        assertNull(RenderRecord.write(scorePath, text(Config.DEFAULTS, "2026-12-17T10:00:00+01:00"), history))
        assertTrue(RenderRecord.path(scorePath).readText().contains("2026-12-17T10:00"), "the header is updated")
        assertTrue(!Files.exists(history))
    }

    @Test
    fun `without a time in the header the file's modification time is used`() {
        val file = dir.resolve("old.render.yml")
        Files.writeString(file, "bitrate: 128\n")
        val time = OffsetDateTime.parse("2026-01-02T03:04:05Z")
        Files.setLastModifiedTime(file, FileTime.from(time.toInstant()))
        assertEquals(time.toInstant(), RenderRecord.renderedAt(file).toInstant())
    }

    @Test
    fun `two archives with the same time get a number`() {
        RenderRecord.write(scorePath, text(Config.DEFAULTS), history)
        RenderRecord.write(scorePath, text(Config(bitrate = 192).let { Config.DEFAULTS.overriddenBy(it) }), history)
        RenderRecord.write(scorePath, text(Config(bitrate = 256).let { Config.DEFAULTS.overriddenBy(it) }), history)
        assertEquals(
            listOf("${score.baseName}-2026-12-16_213005-2.render.yml", "${score.baseName}-2026-12-16_213005.render.yml"),
            history.listDirectoryEntries().map { it.name }.sorted(),
        )
    }
}
