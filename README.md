# NeuroFotoRF

Offline-first Android photo enhancement app built with Kotlin and Jetpack Compose.

## Project status

The initial Android shell, system Photo Picker, tile geometry, and a dependency-free Kotlin CPU fallback are in the repository. The fallback exposes three modes (detail sharpening, edge-aware smoothing, and contrast/color enhancement), row progress, and cancellation. It is a conventional image-processing fallback, not an AI model.

ONNX inference will be enabled only after a compatible model and its preprocessing/postprocessing contract are verified.

## Requirements

- Android Studio with JDK 21
- Android SDK 35
- Gradle 8.10.2 or compatible (the repository currently uses the Gradle installed by CI; a wrapper is not checked in yet)

## Build

```bash
gradle assembleDebug
gradle testDebugUnitTest
gradle lintDebug
```

## Privacy

Photo processing is intended to run locally on the device. The app does not upload selected images. See [PRIVACY.md](PRIVACY.md).

## Current limitations

- The Kotlin pixel engine is implemented and unit-tested, but is not yet connected to the photo-picker UI or Bitmap decoding.
- No ONNX model is bundled yet. The app must not describe Kotlin fallback output as AI restoration.
- Model download is deliberately not configured until a model license, checksum, input tensor layout, normalization, and output contract are established.
- Tiled blending, EXIF orientation, preview/comparison, save/share, and device-level performance validation remain to be implemented.
