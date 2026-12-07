# HDR mip arithmetic

## Level zero

`HdrMipGenerator.generate` produces tightly packed, little-endian `RGBA32_SFLOAT` levels in linear light. Float inputs represent radiance directly. Copy binary32 components unchanged and widen binary16 exactly, including signed zero. For LDR input, use `Images.toWorking` with the source transfer function and its normal channel-expansion rules. All four components, including alpha, must be finite. Report the offending x, y and channel on rejection.

## Downsampling

Build `MipPlan` for the source dimensions, filter and edge mode. Halve each dimension with floor division, keeping a minimum extent of one. Use the plan’s mapped indices in their original, unfolded row order, including repeated indices at boundaries. Each signed Q24 weight becomes a binary32 coefficient by multiplying by 2⁻²⁴.

For each component, start at binary32 +0. In tap order, multiply the coefficient by the source component and round to binary32, then add to the accumulator and round again. Use nearest-even rounding with gradual underflow. Complete and store the entire horizontal pass before applying the same rule vertically. The vertical result supplies the next level. Keep the two roundings distinct on a GPU by disabling multiply-add contraction and reassociation. Rows may run on separate workers. A 2:1 BOX row preserves a constant exactly when its products by 1/2 are representable. At the subnormal boundary, the specified per-product rounding takes precedence: half of the smallest positive binary32 value rounds to zero, so two such texels reduce to zero.

Alpha uses the same filter as RGB. Negative lobes, HDR highlights and alpha values outside [0,1] survive. The HDR path does no clamping, premultiplication, coverage scaling or vector normalization. Normal-map and coverage settings are invalid. The ordinary alpha-weighting flag has no effect.

## Range

A certified Q24 row sums to one and has negative weight mass at most 1/4. Its absolute weight mass is therefore at most 3/2. One separable reduction has an absolute gain bound of (3/2)² = 9/4. Reject input components whose absolute value exceeds the exact real threshold `Float.MAX_VALUE × 4/9`, with the same coordinates as non-finite input. A legal Radiance maximum, 255.5 × 2¹¹⁹ ≈ 1.70 × 10³⁸, exceeds that threshold. Decoding it remains exact. Each stored reduction must also be finite.

## Output codes

Write little-endian texels in row-major order. Saturation applies at the packing boundary.

| Vulkan format | Conversion |
|---|---|
| R32G32B32A32_SFLOAT | Copy all four binary32 bit patterns, including signed zero. |
| R16G16B16A16_SFLOAT | Limit each component to ±65504, then round to IEEE binary16, nearest-even. Preserve the sign of zero and of negative underflows. |
| B10G11R11_UFLOAT_PACK32 | Clamp negatives and either zero to +0. Round R and G to 5 exponent and 6 fraction bits, B to 5 exponent and 5 fraction bits, nearest-even with subnormals. Saturate at 65024 (R/G) or 64512 (B). Pack at offsets 0, 11 and 22. |
| E5B9G9R9_UFLOAT_PACK32 | Clamp RGB to [0,65408]. Use the EXT shared-exponent rule below. Pack the nine-bit R, G and B mantissas at offsets 0, 9 and 18, and the five-bit exponent at 27. |

The two packed RGB formats discard alpha. For RGB9_E5, let `v` be the largest clamped channel. Choose initial exponent field `E = max(0, floor(log₂(v)) + 16)`, taking zero for black. The step is 2^(E−24). If `floor(v / step + 0.5)` is 512, increment E and double the step. Encode each component as `floor(component / step + 0.5)`. This format’s specified half-up rule also applies when two channels tie for the maximum. [EXT_texture_shared_exponent](https://registry.khronos.org/OpenGL/extensions/EXT/EXT_texture_shared_exponent.txt)
