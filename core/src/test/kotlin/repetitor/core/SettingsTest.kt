package repetitor.core

import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SettingsTest {
    private val home = System.getProperty("user.home")

    @Test
    fun `relative output dir is resolved against the project dir`() {
        assertEquals(Path(home, "Koor", "mp3"), Settings(projectDir = "~/Koor", outputDir = "mp3").outputPath)
    }

    @Test
    fun `absolute output dir is kept`() {
        assertEquals(Path("/data/mp3"), Settings(projectDir = "~/Koor", outputDir = "/data/mp3").outputPath)
        assertEquals(Path(home, "mp3"), Settings(projectDir = "/elders", outputDir = "~/mp3").outputPath)
    }

    @Test
    fun `without a project dir a relative output dir stays relative`() {
        assertEquals(Path("mp3"), Settings(outputDir = "mp3").outputPath)
        assertNull(Settings(projectDir = "~/Koor").outputPath)
    }

    @Test
    fun `later layer wins`() {
        assertEquals("b", Settings(musescore = "a", outputDir = "x").overriddenBy(Settings(musescore = "b")).musescore)
        assertEquals("x", Settings(musescore = "a", outputDir = "x").overriddenBy(Settings(musescore = "b")).outputDir)
    }

    @Test
    fun `history dir`() {
        val score = Path("/koor/kerst/Stuk.mscz")
        assertEquals(Path("/koor/kerst/history"), Settings().historyPath(score), "default: next to the score")
        assertEquals(Path(home, "Koor", "_history"), Settings(projectDir = "~/Koor", historyDir = "_history").historyPath(score))
        assertEquals(Path("/koor/kerst/.history"), Settings(historyDir = ".history").historyPath(score), "relative to the score without a project dir")
        assertEquals(Path(home, "hist"), Settings(projectDir = "/koor", historyDir = "~/hist").historyPath(score))
    }

    @Test
    fun `a settings file with only comments is no settings`() {
        val file = java.nio.file.Files.createTempFile("settings", ".yml")
        try {
            java.nio.file.Files.writeString(file, "# projectDir: ~/Koor\n")
            assertEquals(Settings(), Settings.load(file))
        } finally {
            java.nio.file.Files.delete(file)
        }
    }
}
