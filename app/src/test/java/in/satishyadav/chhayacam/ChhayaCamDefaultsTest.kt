package `in`.satishyadav.chhayacam

import androidx.camera.core.CameraSelector
import `in`.satishyadav.chhayacam.camera.CameraMode
import `in`.satishyadav.chhayacam.camera.CameraUiState
import `in`.satishyadav.chhayacam.camera.CaptureFormat
import `in`.satishyadav.chhayacam.camera.FlashSetting
import `in`.satishyadav.chhayacam.camera.KelvinToRggb
import `in`.satishyadav.chhayacam.camera.LensSwitchEvaluator
import `in`.satishyadav.chhayacam.camera.OrientationHelper
import `in`.satishyadav.chhayacam.camera.ProCapabilities
import `in`.satishyadav.chhayacam.camera.ProControlTab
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
    fun volumeShutterDefaultsOnAndFlashCyclesProperly() {
        assertTrue(CameraUiState().volumeKeyShutterEnabled)
        assertEquals(FlashSetting.ON, FlashSetting.AUTO.next())
        assertEquals(FlashSetting.OFF, FlashSetting.ON.next())
        assertEquals(FlashSetting.TORCH, FlashSetting.OFF.next())
        assertEquals(FlashSetting.AUTO, FlashSetting.TORCH.next())
    }

    @Test
    fun rawGateRequiresCapabilityMaxNativeResolutionAndStrictlyAbove720p() {
        val maxNative = SensorSize(4032, 3024)
        val lowerRes = SensorSize(1920, 1080)
        val res720p = SensorSize(1280, 720)

        // Valid: RAW supported + max native selected + > 720p
        assertTrue(
            RawCapabilityGate.isRawToggleAllowed(
                hasRawCapability = true,
                supportsRawAbove720p = true,
                selectedResolution = maxNative,
                maxNativeResolution = maxNative
            )
        )

        // Rejected: lower resolution selected even though > 720p
        assertFalse(
            RawCapabilityGate.isRawToggleAllowed(
                hasRawCapability = true,
                supportsRawAbove720p = true,
                selectedResolution = lowerRes,
                maxNativeResolution = maxNative
            )
        )

        // Rejected: max native is exactly 720p (height == 720, not strictly > 720)
        assertFalse(
            RawCapabilityGate.isRawToggleAllowed(
                hasRawCapability = true,
                supportsRawAbove720p = true,
                selectedResolution = res720p,
                maxNativeResolution = res720p
            )
        )

        // Rejected: sensor lacks RAW capability
        assertFalse(
            RawCapabilityGate.isRawToggleAllowed(
                hasRawCapability = false,
                supportsRawAbove720p = false,
                selectedResolution = maxNative,
                maxNativeResolution = maxNative
            )
        )
    }

    @Test
    fun loweringResolutionRevertsRawCaptureToJpegAndHidesRawTab() {
        val maxNative = SensorSize(4032, 3024)
        val lowerRes = SensorSize(1920, 1080)
        val caps = ProCapabilities(
            lensFacing = CameraSelector.LENS_FACING_BACK,
            hardwareLevelLabel = "FULL",
            hasRawCapability = true,
            supportsRawAbove720p = true,
            supportsRawOutputFormat = true,
            supportsRawJpegOutputFormat = true,
            maxRawResolution = maxNative,
            maxJpegResolution = maxNative,
            availablePhotoResolutions = listOf(maxNative, lowerRes)
        )
        val initial = CameraUiState(
            activeMode = CameraMode.PRO,
            activeProTab = ProControlTab.RAW,
            captureFormat = CaptureFormat.RAW_JPEG,
            selectedPhotoResolution = maxNative,
            proCapabilities = caps
        )
        assertTrue(initial.isRawToggleAvailable)

        val lowered = LensSwitchEvaluator.onPhotoResolutionSelected(initial, lowerRes)
        assertFalse(lowered.isRawToggleAvailable)
        assertEquals(CaptureFormat.JPEG, lowered.captureFormat)
        assertEquals(ProControlTab.ISO, lowered.activeProTab)

        // Raising back to max native re-enables RAW toggle cleanly
        val restored = LensSwitchEvaluator.onPhotoResolutionSelected(lowered, maxNative)
        assertTrue(restored.isRawToggleAvailable)
    }

    @Test
    fun lensSwitchingResetsAndReEvaluatesRawAbove720pGateAccurately() {
        val backMax = SensorSize(4032, 3024)
        val backRaw = RawCapabilityGate.evaluate(
            hasRawCapability = true,
            rawOutputSizes = listOf(backMax)
        )
        val backCaps = ProCapabilities(
            lensFacing = CameraSelector.LENS_FACING_BACK,
            hardwareLevelLabel = "FULL",
            hasFlashUnit = true,
            supportsManualSensor = true,
            hasRawCapability = backRaw.hasRawCapability,
            supportsRawAbove720p = backRaw.supportsRawAbove720p,
            supportsRawOutputFormat = true,
            supportsRawJpegOutputFormat = true,
            maxRawResolution = backRaw.maxRawSize,
            maxJpegResolution = backMax,
            availablePhotoResolutions = listOf(backMax),
            isoMin = 100,
            isoMax = 3200
        )

        val initialBackState = CameraUiState(
            lensFacing = CameraSelector.LENS_FACING_BACK,
            zoomRatio = 2.5f,
            flashSetting = FlashSetting.TORCH,
            captureFormat = CaptureFormat.RAW_JPEG,
            selectedPhotoResolution = backMax,
            extensionActiveLabel = "Bokeh",
            proCapabilities = backCaps,
            proSettings = ProSettings(manualExposureEnabled = true, iso = 1600)
        )

        val switchingToFront = LensSwitchEvaluator.onLensSwitchRequested(
            current = initialBackState,
            nextLensFacing = CameraSelector.LENS_FACING_FRONT
        )
        assertEquals(CameraSelector.LENS_FACING_FRONT, switchingToFront.lensFacing)
        assertEquals(CaptureFormat.JPEG, switchingToFront.captureFormat)
        assertEquals(FlashSetting.OFF, switchingToFront.flashSetting)
        assertFalse(switchingToFront.proCapabilities.supportsRawAbove720p)
        assertFalse(switchingToFront.proSettings.manualExposureEnabled)

        val frontRaw = RawCapabilityGate.evaluate(
            hasRawCapability = true,
            rawOutputSizes = listOf(SensorSize(1280, 720))
        )
        val frontCaps = ProCapabilities(
            lensFacing = CameraSelector.LENS_FACING_FRONT,
            hardwareLevelLabel = "LIMITED",
            hasFlashUnit = false,
            supportsManualSensor = false,
            hasRawCapability = frontRaw.hasRawCapability,
            supportsRawAbove720p = frontRaw.supportsRawAbove720p,
            maxRawResolution = frontRaw.maxRawSize,
            maxJpegResolution = SensorSize(3264, 2448),
            availablePhotoResolutions = listOf(SensorSize(3264, 2448)),
            isoMin = 100,
            isoMax = 800
        )
        val frontProbed = LensSwitchEvaluator.onLensCapabilitiesProbed(switchingToFront, frontCaps)
        assertFalse(frontProbed.isRawToggleAvailable)
        assertEquals(CaptureFormat.JPEG, frontProbed.captureFormat)

        val switchingToBack = LensSwitchEvaluator.onLensSwitchRequested(
            current = frontProbed,
            nextLensFacing = CameraSelector.LENS_FACING_BACK
        )
        val backReProbed = LensSwitchEvaluator.onLensCapabilitiesProbed(switchingToBack, backCaps)
        assertTrue(backReProbed.isRawToggleAvailable)
        assertEquals(backMax, backReProbed.proCapabilities.maxRawResolution)
    }

    @Test
    fun kelvinToRggbAppliesInverseCompensation() {
        val tungsten = KelvinToRggb.calculate(3200)
        val shade = KelvinToRggb.calculate(7500)
        // Warm tungsten light needs higher blue gain than red gain to neutralize
        assertTrue(tungsten.blue > tungsten.red)
        // Cool shade light needs higher red gain than blue gain to neutralize
        assertTrue(shade.red > shade.blue)
    }

    @Test
    fun orientationHelperSnapsWithHysteresisAndShortestPath() {
        assertEquals(90, OrientationHelper.snapDegrees(-1, 90))
        assertEquals(0, OrientationHelper.snapDegrees(52, 0))
        assertEquals(90, OrientationHelper.snapDegrees(75, 0))
        assertEquals(180, OrientationHelper.snapDegrees(185, 90))
        assertEquals(270, OrientationHelper.snapDegrees(275, 180))
        assertEquals(0, OrientationHelper.snapDegrees(355, 270))
        assertEquals(0f, OrientationHelper.shortestAngleTarget(90f, 0), 0.001f)
        assertEquals(-90f, OrientationHelper.shortestAngleTarget(0f, 90), 0.001f)
    }
}
