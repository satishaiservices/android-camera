# ChhayaCam

Native offline-first Android camera app built with **Kotlin**, **Jetpack Compose**, **Material 3**, and **CameraX 1.6.2** (including Camera2 Interop via `Camera2CameraControl`).

- **Package:** `in.satishyadav.chhayacam`
- **SDK:** `minSdk 29` (Android 10) · `compileSdk 36` / `targetSdk 36` (Android 16)
- **Privacy:** 100% offline-first, zero ads, zero analytics, zero telemetry, **no `INTERNET` permission**

## Design & Features

### Single Default Coffee Theme
- **Day Mode (Light Coffee / Latte):** `#F5EFE6` surface · `#E6D5C3` accent · `#3E2723` text
- **Night Mode (Muted Dark Coffee):** `#1C1613` surface · `#2E241E` accent · `#EFE5DC` text
- **3-state toggle (top-left):**
  - `A` = Auto (default on launch, follows system/schedule)
  - Sun = Forced Day (Light Coffee)
  - Moon = Forced Night (Dark Coffee)

### Main Viewfinder Shell
- Full-bleed distraction-free `CameraXViewfinder` preview with tap-to-focus (`MutableCoordinateTransformer`) and pinch-to-zoom.
- **Top bar:** 3-state Theme toggle (left), Color Filters tray icon, three-dot Settings menu (`⋮`), and compact circular `i` (About) button (top-right).
- **Bottom bar:** Mode strip (`Photo`, `Video`, `Pro`, `Portrait`, `Night`), circular last-capture Thumbnail preview (left), circular Shutter button (center), and Camera Flip icon (right).
- **Camera2 Interop (`Pro` mode):** EV compensation, manual ISO, shutter speed, and manual focus distance queried from device `CameraCharacteristics`.
- **CameraX Extensions:** Vendor `BOKEH` (`Portrait`) and `NIGHT` (`Night`) modes with graceful fallback.
- **Scoped Storage:** Photos save to `DCIM/ChhayaCam` and videos save to `Movies/ChhayaCam` with zero storage permissions.

## Build (GitHub Actions CI / Zero Local Footprint)

The repository includes an official Gradle `8.14.3` wrapper (`distributionSha256Sum` verified) and a QA-gated GitHub Actions CI/CD workflow at [.github/workflows/build-chhayacam.yml](.github/workflows/build-chhayacam.yml) that runs:
1. Automated unit tests (`./gradlew testDebugUnitTest`)
2. Android Lint static analysis (`./gradlew lintRelease`)
3. Security, privacy (zero `INTERNET` / `AD_ID` / tracking permissions), and R8/ProGuard verification
4. Gated release build (`build-release-apk`, `needs: [qa-and-unit-tests]`) producing `ChhayaCam.apk` + `chhayacam-qa-report.md`

```bash
./gradlew testDebugUnitTest assembleDebug
```
