# Stage 4 — CIE Lab colorization foundation

This stage adds model-independent color science utilities used by a later local colorization model.

- Convert source sRGB pixels to linear RGB and calculate CIE L* under D65.
- Preserve the source L* channel and combine it with predicted a*/b* chroma.
- Convert Lab back to sRGB with gamut clamping.
- Reject dimension mismatches; replace non-finite predicted chroma with neutral chroma and clamp finite values to the Lab channel range.
- Unit tests cover grayscale round-trip, chroma application, non-finite values, clamping, and invalid dimensions.

This is not itself an AI colorizer and does not infer historically accurate colors. It does not activate or download DDColor weights. The exact model export, tensor contract, runtime compatibility, and rights to weights/training data remain separate gates.