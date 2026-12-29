package `in`.satishyadav.chhayacam

import androidx.camera.core.CameraSelector
import `in`.satishyadav.chhayacam.camera.CameraEffectTargetPolicy
import `in`.satishyadav.chhayacam.camera.CameraLensCandidate
import `in`.satishyadav.chhayacam.camera.CameraMode
import `in`.satishyadav.chhayacam.camera.CameraUiState
import `in`.satishyadav.chhayacam.camera.CaptureFormat
import `in`.satishyadav.chhayacam.camera.ExtensionLensSelector
import `in`.satishyadav.chhayacam.camera.ExtraMode
import `in`.satishyadav.chhayacam.camera.FilmFilter
import `in`.satishyadav.chhayacam.camera.FilterSwitchPolicy
import `in`.satishyadav.chhayacam.camera.FlashSetting
import `in`.satishyadav.chhayacam.camera.HardwareCapabilityGate
import `in`.satishyadav.chhayacam.camera.KelvinToRggb
import `in`.satishyadav.chhayacam.camera.LensSwitchEvaluator
import `in`.satishyadav.chhayacam.camera.MediaItem
import `in`.satishyadav.chhayacam.camera.MediaPagerHelper
import `in`.satishyadav.chhayacam.camera.OrientationHelper
import `in`.satishyadav.chhayacam.camera.ProCapabilities
import `in`.satishyadav.chhayacam.camera.ProControlTab
import `in`.satishyadav.chhayacam.camera.ProSettings
import `in`.satishyadav.chhayacam.camera.RawCapabilityGate
import `in`.satishyadav.chhayacam.camera.SaveFolderPolicy
import `in`.satishyadav.chhayacam.camera.SensorSize
import `in`.satishyadav.chhayacam.camera.VideoProfileHelper
import `in`.satishyadav.chhayacam.camera.VideoProfileOption
import `in`.satishyadav.chhayacam.camera.VideoRecordingPhase
import `in`.satishyadav.chhayacam.camera.VideoRecordingStateMachine
import `in`.satishyadav.chhayacam.camera.WatermarkPlacement
import `in`.satishyadav.chhayacam.camera.WatermarkSettings
import `in`.satishyadav.chhayacam.camera.WhiteBalancePreset
import `in`.satishyadav.chhayacam.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun filmFilterCatalogAndSelectionStateWorkAccurately() {
        val filters = FilmFilter.entries
        assertEquals(15, filters.size)
        assertEquals((0..14).toList(), filters.map { it.shaderIndex })
        assertEquals(FilmFilter.ORIGINAL, CameraUiState().activeFilter)

        val selectedBw = CameraUiState().copy(activeFilter = FilmFilter.BW_MONO)
        assertEquals(FilmFilter.BW_MONO, selectedBw.activeFilter)
        assertEquals(1, selectedBw.activeFilter.shaderIndex)

        assertEquals("Old Film B&W", filters[13].label)
        assertEquals("Vintage B&W", filters[14].label)
    }

    @Test
    fun hardwareCapabilityFallbackDisablesUnsupportedProSlidersAndExtraModes() {
        // Simulate an older LEGACY Android 10 sensor with no manual controls, no RAW, no Slow-Mo, no Time-Lapse
        val legacyCaps = ProCapabilities(
            lensFacing = CameraSelector.LENS_FACING_BACK,
            hardwareLevelLabel = "LEGACY",
            hasFlashUnit = false,
            supportsManualSensor = false,
            supportsAeLock = false,
            supportsManualAwbKelvin = false,
            availableWbPresets = listOf(WhiteBalancePreset.AUTO),
            availableEdgeModes = emptyList(),
            availableNoiseReductionModes = emptyList(),
            hasRawCapability = false,
            supportsRawAbove720p = false,
            minFocusDistance = 0f,
            evMin = 0,
            evMax = 0,
            availableExtraModes = setOf(ExtraMode.QR_SCANNER, ExtraMode.DOCUMENT_SCANNER, ExtraMode.PANORAMA),
            slowMotionFpsLabel = null
        )

        // All unsupported Pro sliders MUST gracefully report false
        assertFalse(HardwareCapabilityGate.isProTabSupported(ProControlTab.ISO, legacyCaps, false))
        assertFalse(HardwareCapabilityGate.isProTabSupported(ProControlTab.SHUTTER, legacyCaps, false))
        assertFalse(HardwareCapabilityGate.isProTabSupported(ProControlTab.FOCUS, legacyCaps, false))
        assertFalse(HardwareCapabilityGate.isProTabSupported(ProControlTab.WB, legacyCaps, false))
        assertFalse(HardwareCapabilityGate.isProTabSupported(ProControlTab.EV, legacyCaps, false))
        assertFalse(HardwareCapabilityGate.isProTabSupported(ProControlTab.EDGE, legacyCaps, false))
        assertFalse(HardwareCapabilityGate.isProTabSupported(ProControlTab.NR, legacyCaps, false))
        assertFalse(HardwareCapabilityGate.isProTabSupported(ProControlTab.RAW, legacyCaps, false))

        // Unsupported Slow Motion & Time-Lapse gracefully disabled
        assertTrue(HardwareCapabilityGate.isExtraModeSupported(ExtraMode.QR_SCANNER, legacyCaps))
        assertFalse(HardwareCapabilityGate.isExtraModeSupported(ExtraMode.SLOW_MOTION, legacyCaps))
        assertFalse(HardwareCapabilityGate.isExtraModeSupported(ExtraMode.TIME_LAPSE, legacyCaps))
    }

    @Test
    fun videoProfileHelperGates30And60FpsAccurately() {
        val rangesWith60 = listOf(15 to 30, 30 to 30, 60 to 60)
        // 1080p with 16.6ms min frame duration supports both 30 and 60fps
        assertEquals(true to true, VideoProfileHelper.buildSupportedFps(rangesWith60, 16_666_667L))
        // 4K with 33.3ms min frame duration supports 30fps ONLY (4K60 blocked)
        assertEquals(true to false, VideoProfileHelper.buildSupportedFps(rangesWith60, 33_333_333L))

        val profiles = listOf(
            VideoProfileOption(SensorSize(1280, 720), supports30Fps = true, supports60Fps = true),
            VideoProfileOption(SensorSize(1920, 1080), supports30Fps = true, supports60Fps = true),
            VideoProfileOption(SensorSize(3840, 2160), supports30Fps = true, supports60Fps = false)
        )
        assertTrue(VideoProfileHelper.supports1080p(profiles))
        assertTrue(VideoProfileHelper.supports4K(profiles))
        assertEquals(SensorSize(1920, 1080), VideoProfileHelper.pickBestDefaultVideoProfile(profiles)?.size)
    }

    @Test
    fun defaultsAndWatermarkBottomLeftPlacementAreCorrect() {
        val state = CameraUiState()
        // Controls
        assertTrue(state.volumeKeyShutterEnabled)
        // Privacy & Storage
        assertFalse(state.gpsLocationTagEnabled)
        assertFalse(state.watermarkSettings.enabled)
        assertEquals(WatermarkPlacement.BOTTOM_LEFT, state.watermarkSettings.placement)
        // Framing aids
        assertFalse(state.gridRuleOfThirdsEnabled)
        assertFalse(state.gridGoldenRatioEnabled)
        assertFalse(state.horizonLevelerEnabled)
        // Flash cycling
        assertEquals(FlashSetting.ON, FlashSetting.AUTO.next())
        assertEquals(FlashSetting.OFF, FlashSetting.ON.next())
        assertEquals(FlashSetting.TORCH, FlashSetting.OFF.next())
        assertEquals(FlashSetting.AUTO, FlashSetting.TORCH.next())
    }

    @Test
    fun watermarkBuildsCleanBottomLeftStampText() {
        val wm = WatermarkSettings(
            enabled = true,
            customText = "Satish Yadav",
            includeDateTime = true,
            includeDeviceName = true,
            placement = WatermarkPlacement.BOTTOM_LEFT
        )
        assertEquals(WatermarkPlacement.BOTTOM_LEFT, wm.placement)
        assertEquals(
            "Satish Yadav · Nokia 8.1 · 29 Dec 2026",
            wm.buildStampLine("29 Dec 2026", "Nokia 8.1")
        )
        val textOnly = WatermarkSettings(
            enabled = true,
            customText = "ChhayaCam",
            includeDateTime = false,
            includeDeviceName = false
        )
        assertEquals("ChhayaCam", textOnly.buildStampLine("29 Dec 2026", "Nokia 8.1"))
    }

    @Test
    fun rawGateRequiresCapabilityMaxNativeResolutionAndStrictlyAbove720p() {
        val maxNative = SensorSize(4032, 3024)
        val lowerRes = SensorSize(1920, 1080)
        val res720p = SensorSize(1280, 720)

        assertTrue(RawCapabilityGate.isRawToggleAllowed(true, true, maxNative, maxNative))
        assertFalse(RawCapabilityGate.isRawToggleAllowed(true, true, lowerRes, maxNative))
        assertFalse(RawCapabilityGate.isRawToggleAllowed(true, true, res720p, res720p))
        assertFalse(RawCapabilityGate.isRawToggleAllowed(false, false, maxNative, maxNative))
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
            availablePhotoResolutions = listOf(lowerRes, maxNative)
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

        val restored = LensSwitchEvaluator.onPhotoResolutionSelected(lowered, maxNative)
        assertTrue(restored.isRawToggleAvailable)
    }

    @Test
    fun lensSwitchingResetsAndReEvaluatesRawAbove720pGateAccurately() {
        val backMax = SensorSize(4032, 3024)
        val backRaw = RawCapabilityGate.evaluate(true, listOf(backMax))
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
            videoTorchEnabled = true,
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
        assertFalse(switchingToFront.videoTorchEnabled)
        assertFalse(switchingToFront.proCapabilities.supportsRawAbove720p)
        assertFalse(switchingToFront.proSettings.manualExposureEnabled)

        val frontRaw = RawCapabilityGate.evaluate(true, listOf(SensorSize(1280, 720)))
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
        assertTrue(tungsten.blue > tungsten.red)
        assertTrue(shade.red > shade.blue)
    }

    @Test
    fun cameraEffectTargetBitmaskNeverUsesUnsupportedImageCapturePreviewPair() {
        val photoJpeg = CameraEffectTargetPolicy.resolveTargets(isVideoMode = false, shouldApplyFilter = true, isRawCapture = false)
        val photoRaw = CameraEffectTargetPolicy.resolveTargets(isVideoMode = false, shouldApplyFilter = true, isRawCapture = true)
        val videoFiltered = CameraEffectTargetPolicy.resolveTargets(isVideoMode = true, shouldApplyFilter = true, isRawCapture = false)
        val bypassed = CameraEffectTargetPolicy.resolveTargets(isVideoMode = false, shouldApplyFilter = false, isRawCapture = false)

        assertTrue(CameraEffectTargetPolicy.isSupportedBitmask(photoJpeg))
        assertTrue(CameraEffectTargetPolicy.isSupportedBitmask(photoRaw))
        assertTrue(CameraEffectTargetPolicy.isSupportedBitmask(videoFiltered))
        assertTrue(CameraEffectTargetPolicy.isSupportedBitmask(bypassed))

        // Photo modes use PREVIEW only (filter baked onto JPEG bitmap on save), Video uses PREVIEW | VIDEO_CAPTURE
        assertEquals(CameraEffectTargetPolicy.TARGET_PREVIEW, photoJpeg)
        assertEquals(CameraEffectTargetPolicy.TARGET_PREVIEW, photoRaw)
        assertEquals(CameraEffectTargetPolicy.TARGET_PREVIEW_AND_VIDEO, videoFiltered)
        assertEquals(CameraEffectTargetPolicy.TARGET_NONE, bypassed)
    }

    @Test
    fun videoRecordingStateMachineStrictlyTransitionsThroughFinalize() {
        var phase = VideoRecordingPhase.IDLE
        phase = VideoRecordingStateMachine.onStartRequested(phase)
        assertEquals(VideoRecordingPhase.STARTING, phase)
        phase = VideoRecordingStateMachine.onEventStart()
        assertEquals(VideoRecordingPhase.RECORDING, phase)
        phase = VideoRecordingStateMachine.onEventPause(phase)
        assertEquals(VideoRecordingPhase.PAUSED, phase)
        phase = VideoRecordingStateMachine.onEventResume(phase)
        assertEquals(VideoRecordingPhase.RECORDING, phase)
        // Stop request moves to STOPPING (never jumps straight to IDLE before Finalize)
        phase = VideoRecordingStateMachine.onStopRequested(phase)
        assertEquals(VideoRecordingPhase.STOPPING, phase)
        phase = VideoRecordingStateMachine.onEventFinalize()
        assertEquals(VideoRecordingPhase.IDLE, phase)
    }

    @Test
    fun saveFolderPolicyDefaultsToDcimAndFallsBackCleanly() {
        val defaultFolder = SaveFolderPolicy.resolve(null, null, hasPersistedPermission = false)
        assertEquals("DCIM/ChhayaCam/", defaultFolder.displayPath)
        assertFalse(defaultFolder.isCustom)

        val customActive = SaveFolderPolicy.resolve(
            customTreeUri = "content://com.android.externalstorage.documents/tree/primary%3APictures%2FMyCam",
            customDisplayName = "Pictures/MyCam",
            hasPersistedPermission = true
        )
        assertTrue(customActive.isCustom)
        assertEquals("Pictures/MyCam", customActive.displayPath)

        // Revoked permission falls back cleanly to DCIM/ChhayaCam/
        val revoked = SaveFolderPolicy.resolve(
            customTreeUri = "content://com.android.externalstorage.documents/tree/primary%3APictures%2FMyCam",
            customDisplayName = "Pictures/MyCam",
            hasPersistedPermission = false
        )
        assertFalse(revoked.isCustom)
        assertEquals("DCIM/ChhayaCam/", revoked.displayPath)
    }

    @Test
    fun extensionLensSelectorPicksSupportedLensAndFallsBackSilently() {
        val multiLens = listOf(
            CameraLensCandidate("0", CameraSelector.LENS_FACING_BACK, supportsExtension = false),
            CameraLensCandidate("1", CameraSelector.LENS_FACING_FRONT, supportsExtension = true),
            CameraLensCandidate("2", CameraSelector.LENS_FACING_BACK, supportsExtension = true)
        )
        val pickedBack = ExtensionLensSelector.selectBestLens(multiLens, CameraSelector.LENS_FACING_BACK)
        assertEquals("2", pickedBack.selectedCameraId)
        assertTrue(pickedBack.extensionEnabled)
        assertEquals(null, pickedBack.fallbackMessage)

        val singleLensNoExt = listOf(
            CameraLensCandidate("0", CameraSelector.LENS_FACING_BACK, supportsExtension = false)
        )
        val fallback = ExtensionLensSelector.selectBestLens(singleLensNoExt, CameraSelector.LENS_FACING_BACK)
        assertEquals("0", fallback.selectedCameraId)
        assertFalse(fallback.extensionEnabled)
        // Must NEVER emit a floating warning banner when unsupported
        assertEquals(null, fallback.fallbackMessage)
    }

    @Test
    fun filterSwitchingNeverTriggersCameraRebind() {
        for (from in FilmFilter.entries) {
            for (to in FilmFilter.entries) {
                assertFalse(FilterSwitchPolicy.requiresCameraRebind(from, to))
            }
        }
    }

    @Test
    fun mediaPagerOrdersNewestFirstAndDetectsVideos() {
        val entries = listOf(
            100L to "Chhaya_001.jpg",
            300L to "Chhaya_003.jpg",
            200L to "Chhaya_002.mp4"
        )
        assertEquals(
            listOf("Chhaya_003.jpg", "Chhaya_002.mp4", "Chhaya_001.jpg"),
            MediaPagerHelper.orderNewestFirst(entries)
        )
        assertTrue(MediaPagerHelper.isVideoFileName("Chhaya_002.mp4"))
        assertTrue(MediaPagerHelper.isVideoFileName("clip", isVideoFlag = true))
        assertFalse(MediaPagerHelper.isVideoFileName("Chhaya_003.jpg"))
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
