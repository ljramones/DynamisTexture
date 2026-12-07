# Material slots

Use `CookSettings.defaults(usage)` for AUTO storage, BALANCED search and full mip chains. All choices use cook version 3. Explicit BC1–BC3 break equal-error ties toward narrower RGB565 endpoints. The renderer can read the actual Vulkan format from KTX2. The material supplies the slot's semantics and opacity policy.

| Usage | AUTO | Stored channels and renderer interpretation |
|---|---|---|
| COLOR | BC7 | Sample RGB with the declared transfer. Use alpha only when the material uses source opacity. |
| COLOR_CUTOUT | BC7 | Sample colour and use alpha for the material's coverage test. Cook with the same threshold the renderer uses. |
| NORMAL | BC5 UNORM | Sample linear R and G as encoded unit-normal X and Y, then reconstruct positive Z. |
| DATA, one decoded channel | BC4 UNORM | Read R as the scalar value. |
| DATA, multiple decoded channels | BC7 UNORM | Read the independent linear data channels. |

## Explicit storage

| Format | Usages | Stored channels and sampling |
|---|---|---|
| BC1 | All | A source without alpha selects BC1_RGB. In three-colour mode its black palette entry is opaque. A renderer mapping it to DXGI BC1 must ignore sampled alpha, which DXGI can return as zero there. A source with alpha selects BC1_RGBA and preserves a binary mask. |
| BC2 | All | RGB and four-bit alpha; the stored alpha code decodes to a multiple of 17/255. |
| BC3 | All | RGB and interpolated alpha. Binary-alpha blocks stay binary. Use BC3 or BC7 for smooth source opacity. |
| BC4 or BC4_SNORM | DATA, NORMAL | Read R, in [0,1] or [−1,1] respectively. For NORMAL this is the normalized X component only. |
| BC5 or BC5_SNORM | DATA, NORMAL | Read linear R and G. DATA stores channels 0 and 1. NORMAL stores unit-normal X and Y. |
| BC7 | All | Four colour/data channels. An image without source alpha may decode alpha as 254/255 or 1. Use material opacity for an opaque slot (TD8). |
| RGBA8 | All | Four uncompressed eight-bit channels with the material's transfer policy. |

Colour usages retain the decoded transfer, and alpha is linear. DATA and NORMAL treat source samples as linear even when the PNG declares sRGB. Single-channel input expands as luminance before selecting output channels. BC4 and BC5 require DATA or NORMAL. Signed targets quantize symmetrically to −127 through 127. [Mip arithmetic](mip-arithmetic.md)

## Normals

The cooker renormalizes the tangent-space vector at every level. For BC5 UNORM recover the signed components as `x = 2*r - 1` and `y = 2*g - 1`. For BC5 SNORM the sampler supplies signed X and Y directly. In both cases compute `z = sqrt(max(0, 1 - x*x - y*y))`. Two-channel storage represents the positive-Z hemisphere. Normalize the reconstructed vector when the consumer requires a unit direction. [Evidence for the AUTO choice](benchmarks/bc45-g2-2026-12-06.md)

## BC1 opacity

For COLOR_CUTOUT the cooker preserves coverage during mip generation and compares each level's working alpha with `alphaThreshold` before packing its one-bit mask. A sample exactly at the threshold is opaque. For other usages, a BC1 source with an alpha channel must already have binary alpha. Filtering that mask can produce intermediate values in reduced levels; the cooker selects the nearest binary endpoint at a midpoint of 0.5. Smooth colour sources are rejected with a diagnostic naming BC3 and BC7.
