# NeuroFotoRF

Offline-first Android photo enhancement app built with Kotlin and Jetpack Compose.

## Project status

This repository is being initialized. The first milestone is a buildable Android application with a privacy-preserving image pipeline and a deterministic Kotlin fallback. ONNX model inference will be enabled only after a compatible model and its preprocessing/postprocessing contract are verified.

## Requirements

- Android Studio with JDK 21
- Android SDK 35
- Gradle wrapper (Gradle 8.10.2)

## Build

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

## Privacy

Photo processing is intended to run locally on the device. The app does not upload selected images. See [PRIVACY.md](PRIVACY.md).

## Current limitations

- No ONNX model is bundled yet. The app must not describe Kotlin fallback output as AI restoration.
- Model download is deliberately not configured until a model license, checksum, input tensor layout, normalization, and output contract are established.
- Device-level performance and large-image memory behavior require validation on physical devices.
