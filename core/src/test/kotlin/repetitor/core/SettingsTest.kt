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
}
