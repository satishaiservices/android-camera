package `in`.satishyadav.chhayacam

import androidx.camera.core.CameraSelector
import `in`.satishyadav.chhayacam.camera.CameraMode
import `in`.satishyadav.chhayacam.camera.CameraUiState
import `in`.satishyadav.chhayacam.camera.LensSwitchEvaluator
import `in`.satishyadav.chhayacam.camera.OrientationHelper
import `in`.satishyadav.chhayacam.camera.ProCapabilities
import `in`.satishyadav.chhayacam.camera.ProSettings
import `in`.satishyadav.chhayacam.camera.RawCapabilityGate
import `in`.satishyadav.chhayacam.camera.SensorSize
import `in`.satishyadav.chhayacam.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChhayaCamDefaultsTest {

    @Test
    fun themeModeCyclesAutoToDayToNightToAuto() {
        assertEquals(ThemeMode.AUTO, ThemeMode.entries.first())
        assertEquals(ThemeMode.DAY, ThemeMode.AUTO.next())
        assertEquals(ThemeMode.NIGHT, ThemeMode.DAY.next())
        assertEquals(ThemeMode.AUTO, ThemeMode.NIGHT.next())
    }

    @Test
    fun modeStripContainsExactRequestedModesInOrder() {
        val labels = CameraMode.entries.map { it.label }
        assertEquals(listOf("Photo", "Video", "Pro", "Portrait", "Night"), labels)
    }

    @Test
    fun rawGateRequiresCapabilityAndOutputStrictlyAbove720p() {
        val backRaw = RawCapabilityGate.evaluate(
            hasRawCapability = true,
            rawOutputSizes = listOf(SensorSize(1280, 720), SensorSize(4032, 3024))
        )
        assertTrue(backRaw.supportsRawAbove720p)
        assertEquals(SensorSize(4032, 3024), backRaw.maxRawSize)

        // Exact 720p boundary must fail the strictly > 720p gate
        val exact720p = RawCapabilityGate.evaluate(
            hasRawCapability = true,
            rawOutputSizes = listOf(SensorSize(1280, 720))
        )
        assertFalse(exact720p.supportsRawAbove720p)
        assertNull(exact720p.maxRawSize)

        // Portrait-oriented 720p boundary must also fail
        val portrait720p = RawCapabilityGate.evaluate(
            hasRawCapability = true,
            rawOutputSizes = listOf(SensorSize(720, 1280))
        )
        assertFalse(portrait720p.supportsRawAbove720p)
        assertNull(portrait720p.maxRawSize)

        // High-res sizes without RAW capability flag must fail
        val noCapability = RawCapabilityGate.evaluate(
            hasRawCapability = false,
            rawOutputSizes = listOf(SensorSize(4032, 3024))
        )
        assertFalse(noCapability.supportsRawAbove720p)
        assertNull(noCapability.maxRawSize)
    }

    @Test
    fun lensSwitchingResetsAndReEvaluatesRawAbove720pGateAccurately() {
        val backRaw = RawCapabilityGate.evaluate(
            hasRawCapability = true,
            rawOutputSizes = listOf(SensorSize(4032, 3024))
        )
        val backCaps = ProCapabilities(
            lensFacing = CameraSelector.LENS_FACING_BACK,
            hardwareLevelLabel = "FULL",
            supportsManualSensor = true,
            hasRawCapability = backRaw.hasRawCapability,
            supportsRawAbove720p = backRaw.supportsRawAbove720p,
            maxRawResolution = backRaw.maxRawSize,
            maxJpegResolution = SensorSize(4032, 3024),
            isoMin = 100,
            isoMax = 3200
        )

        val initialBackState = CameraUiState(
            lensFacing = CameraSelector.LENS_FACING_BACK,
            zoomRatio = 2.5f,
            extensionActiveLabel = "Bokeh",
            proCapabilities = backCaps,
            proSettings = ProSettings(manualExposureEnabled = true, iso = 1600)
        )

        // 1) Flip to front: stale RAW > 720p, manual exposure, zoom, and extension flags MUST reset immediately.
        val switchingToFront = LensSwitchEvaluator.onLensSwitchRequested(
            current = initialBackState,
            nextLensFacing = CameraSelector.LENS_FACING_FRONT
        )
        assertEquals(CameraSelector.LENS_FACING_FRONT, switchingToFront.lensFacing)
        assertEquals(1, switchingToFront.cameraFlipCount)
        assertEquals(1f, switchingToFront.zoomRatio, 0.001f)
        assertNull(switchingToFront.extensionActiveLabel)
        assertFalse(switchingToFront.proCapabilities.hasRawCapability)
        assertFalse(switchingToFront.proCapabilities.supportsRawAbove720p)
        assertNull(switchingToFront.proCapabilities.maxRawResolution)
        assertFalse(switchingToFront.proSettings.manualExposureEnabled)

        // 2) Probe front camera whose RAW output is only 1280x720 -> RAW > 720p gate must stay FALSE.
        val frontRaw = RawCapabilityGate.evaluate(
            hasRawCapability = true,
            rawOutputSizes = listOf(SensorSize(1280, 720))
        )
        val frontCaps = ProCapabilities(
            lensFacing = CameraSelector.LENS_FACING_FRONT,
            hardwareLevelLabel = "LIMITED",
            supportsManualSensor = false,
            hasRawCapability = frontRaw.hasRawCapability,
            supportsRawAbove720p = frontRaw.supportsRawAbove720p,
            maxRawResolution = frontRaw.maxRawSize,
            maxJpegResolution = SensorSize(3264, 2448),
            isoMin = 100,
            isoMax = 800
        )
        val frontProbed = LensSwitchEvaluator.onLensCapabilitiesProbed(switchingToFront, frontCaps)
        assertTrue(frontProbed.proCapabilities.hasRawCapability)
        assertFalse(frontProbed.proCapabilities.supportsRawAbove720p)
        assertNull(frontProbed.proCapabilities.maxRawResolution)
        assertFalse(frontProbed.proSettings.manualExposureEnabled)

        // 3) Flip back to rear lens and re-probe -> RAW > 720p gate accurately re-enables!
        val switchingToBack = LensSwitchEvaluator.onLensSwitchRequested(
            current = frontProbed,
            nextLensFacing = CameraSelector.LENS_FACING_BACK
        )
        assertFalse(switchingToBack.proCapabilities.supportsRawAbove720p)
        val backReProbed = LensSwitchEvaluator.onLensCapabilitiesProbed(switchingToBack, backCaps)
        assertTrue(backReProbed.proCapabilities.supportsRawAbove720p)
        assertEquals(SensorSize(4032, 3024), backReProbed.proCapabilities.maxRawResolution)
        assertEquals(2, backReProbed.cameraFlipCount)
    }

    @Test
    fun orientationHelperSnapsWithHysteresisAndShortestPath() {
        // ORIENTATION_UNKNOWN (-1) preserves previous snapped value
        assertEquals(90, OrientationHelper.snapDegrees(-1, 90))

        // Inside hysteresis deadband stays put
        assertEquals(0, OrientationHelper.snapDegrees(52, 0))

        // Past deadband snaps cleanly
        assertEquals(90, OrientationHelper.snapDegrees(75, 0))
        assertEquals(180, OrientationHelper.snapDegrees(185, 90))
        assertEquals(270, OrientationHelper.snapDegrees(275, 180))
        assertEquals(0, OrientationHelper.snapDegrees(355, 270))

        // Shortest-angle transition from 270° (icon +90°) to 0° (icon 0°) moves -90°, not +270°
        assertEquals(0f, OrientationHelper.shortestAngleTarget(90f, 0), 0.001f)
        // Transition from 0° (icon 0°) to 90° (icon -90°) moves -90°
        assertEquals(-90f, OrientationHelper.shortestAngleTarget(0f, 90), 0.001f)
    }
}
