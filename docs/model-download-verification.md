# Model artifact verification

The active catalogue currently contains one downloadable model: **Real-ESRGAN x4plus, FP32 ONNX**. The app does not download arbitrary ONNX files; the model ID resolves to a pinned catalogue entry in `ModelCatalog.kt`. Keep that Kotlin catalogue and `docs/model-manifest.json` synchronized in the same reviewed commit.

## Trusted artifact identity

- File: `realesrgan-x4plus.onnx`
- Reported upstream size: **63.95 MB** (rounded; the public model card does not expose an exact byte count in its rendered file table).
- Hard download limit: **80 MiB**.
- SHA-256: `4851ec156207d271f5328605d0582eeb851e656227da8aca093ced9e60789291`
- Immutable Hugging Face revision: `107475e49b7d46412cc966481efccc3500955801`
- Approved hosting mirror: `https://models.skillsafe.ai/realesrgan-x4plus@v0.2.5.0/model.onnx`
- Licence: BSD-3-Clause.

The rounded display size is deliberately not copied into `expectedSizeBytes`. A guessed exact byte count would be misleading. The app enforces an 80 MiB upper bound, downloads only over HTTPS, and accepts the artifact only if its complete SHA-256 matches the pinned digest.

## Verify a downloaded artifact

Linux:

```sh
sha256sum realesrgan-x4plus.onnx
```

macOS:

```sh
shasum -a 256 realesrgan-x4plus.onnx
```

Windows PowerShell:

```powershell
Get-FileHash .\realesrgan-x4plus.onnx -Algorithm SHA256
```

The output must equal the 64-character digest above, exactly. Do not trust the filename, file size, HTTP status, ETag, or hosting page as a substitute for the SHA-256 check. The Android downloader repeats this verification on-device before atomically replacing an installed model.

## Hosting and provenance rules

1. Keep the immutable Hugging Face revision and approved HTTPS mirror in sync with `ModelCatalog.kt` and `docs/model-manifest.json`.
2. Do not add a mirror until its operator, immutable artifact identity, HTTPS behavior, byte-range behavior, and checksum have been reviewed.
3. Preserve the BSD-3-Clause notice and upstream attribution with distributed builds.
4. Record the exact byte count only after obtaining it from the pinned artifact itself (for example, a trusted download plus local file measurement or authoritative hosting metadata). Do not derive it from a rounded MB label.
5. For a new model, record source checkpoint, conversion recipe/toolchain, model licence, ONNX opset, input/output tensor contract, exact file size and SHA-256. Run structural validation and a deterministic smoke inference before enabling it.
6. Model downloads are separate from inference. Downloading a model does not mean that the model has been validated on every Android device or that inference performance is guaranteed.

## Current limitations

- The manifest describes the single active super-resolution model only. It does not claim that face restoration, colorization, inpainting, or portrait animation models are available.
- The model's source-side parity report is not a substitute for Android NNAPI/XNNPACK/CPU validation on the supported device matrix.
- Physical-device installation, interrupted-download recovery, low-storage behavior, and inference performance still require the release smoke checklist on actual hardware.
