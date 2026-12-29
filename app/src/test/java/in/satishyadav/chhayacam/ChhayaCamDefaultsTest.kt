package `in`.satishyadav.chhayacam

import `in`.satishyadav.chhayacam.camera.CameraMode
import `in`.satishyadav.chhayacam.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ChhayaCamDefaultsTest {

    @Test
    fun themeModeCyclesAutoToDayToNightToAuto() {
        assertEquals(ThemeMode.AUTO, ThemeMode.values().first())
        assertEquals(ThemeMode.DAY, ThemeMode.AUTO.next())
        assertEquals(ThemeMode.NIGHT, ThemeMode.DAY.next())
        assertEquals(ThemeMode.AUTO, ThemeMode.NIGHT.next())
    }

    @Test
    fun modeStripContainsExactRequestedModesInOrder() {
        val labels = CameraMode.entries.map { it.label }
        assertEquals(listOf("Photo", "Video", "Pro", "Portrait", "Night"), labels)
    }
}
