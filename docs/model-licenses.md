# Third-party model notices

## LaMa (big-lama) ONNX

- Model: LaMa, “Resolution-robust Large Mask Inpainting with Fourier Convolutions,” Roman Suvorov et al., WACV 2022.
- Original project: https://github.com/advimman/lama
- ONNX export: https://huggingface.co/Carve/LaMa-ONNX
- Pinned redistributable mirror: https://huggingface.co/gumka/lama-onnx/tree/d979e5c755d09d8b146fc977c78ec3ea9cdc72ed
- License declared by the model repositories: Apache License 2.0.
- Exact model file SHA-256: `1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6`.
- Training data noted by the model card: Places2, CC-BY 4.0. Preserve attribution to the Places2 authors and review dataset terms before any redistribution of model weights.

The model binary is not bundled in the APK. The application downloads it to private storage only after the user explicitly requests it. The pinned model card and license links above are the authoritative notices for the downloaded artifact.


## DDColor-Tiny ONNX

- Model: DDColor-Tiny, “DDColor: Towards Photo-Realistic Image Colorization via Dual Decoders,” Xiaoyang Kang et al., ICCV 2023.
- ONNX artifact: https://huggingface.co/edgetools/ddcolor/tree/c4c98361d19eda29908cc960be39e8eeb44fc530
- Pinned file: `ddcolor-tiny-fp16.onnx`, SHA-256 `2653da00dc15e54a45e5200b61dbf82ee9ceaf56b02bb9b9657569ac775e82e6`.
- Upstream implementation: https://github.com/piddnad/DDColor/tree/2adb63f2656ac41cbdf7b894cddd94121a3faf13
- Upstream weights: https://huggingface.co/piddnad/ddcolor_paper_tiny/tree/cf9fd99c1d7472689ec7413441c1b799a51866a3
- Publisher-declared license: Apache License 2.0. Preserve attribution to the DDColor authors.
- Training-data note: the upstream checkpoint was trained on ImageNet. ImageNet's access terms restrict dataset use to non-commercial research and education; whether those restrictions extend to trained weights is legally unsettled. Obtain legal review before commercial or public-store distribution.
- The model binary is not bundled in the APK. The app downloads it only after explicit user action and verifies the pinned SHA-256 before use.
