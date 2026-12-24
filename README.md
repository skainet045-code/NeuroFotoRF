# NeuroFotoRF — НейроФото: Улучшение и Реставрация

Offline-first Android app built with Kotlin 2.1, Jetpack Compose Material 3, and ONNX Runtime Android. No C++/NDK code is used.

## Build

- JDK 21
- Android SDK 35
- Gradle 8.10.2
- minSdk 26 / targetSdk 35

```bash
gradle assembleDebug
gradle testDebugUnitTest
gradle lintDebug
```

GitHub Actions runs all three checks on pushes and pull requests. After a successful main-branch run it publishes a source ZIP and debug APK as workflow artifacts.

## Implemented

- System Photo Picker and EXIF-aware, sampled image decoding.
- Three local Kotlin enhancement modes: portrait smoothing, detail sharpening and color enhancement.
- 256px tile geometry with 16px overlap, cancellation checks, progress callbacks and feathered tile compositing.
- ONNX Runtime adapter for RGB NCHW float models, including integer-scale outputs and bounded super-resolution composition.
- MediaStore save to Pictures/NeuroFoto and FileProvider share flow.
- Before/After comparison slider with haptic feedback.
- Private model directory downloader with HTTPS-only URLs and mandatory SHA-256 verification.
- OLED dark Compose UI and privacy policy.

## Important model integration note

No ONNX model binary or model URL is enabled in the app. A Real-ESRGAN x4plus ONNX candidate and its published tensor contract/checksum are documented in [docs/onnx-model-integration.md](docs/onnx-model-integration.md). The model still requires an end-to-end Android inference test before activation. Until then the app uses its Kotlin fallback and works offline. The downloader is an explicit utility and does not run automatically.

## Privacy

Photos are processed locally and are not uploaded. Network access is reserved for an explicitly initiated model download. See [docs/privacy-policy.md](docs/privacy-policy.md).

## Current demo limitation

The in-app demo is generated locally as a sample illustration rather than a licensed photographic asset. It is not a pretrained AI restoration example.
