# BC7 encoder

`BlockEncoder.encode(image, BlockFormat.BC7, settings)` takes an RGBA8 level and returns sixteen bytes per 4×4 block in row-major order. `BlockEncoder.vkFormat(BlockFormat.BC7, image, settings.alphaPolicy())` gives the BC7 Vulkan format. Alpha is straight. Compare stored component codes directly, including sRGB codes.

## Search

For each legal subset pattern, sum the squared component totals divided by the number of valid texels in each subset. Higher scores correspond to lower within-subset squared error about the subset means. Rank all 64 patterns for two and three subsets, restricting mode 0 to its 16 representable patterns. Ties retain the lower partition ID. FAST and BALANCED fit the highest-ranked patterns separately for each mode. BEST visits every representable pattern in ranked order. A partial fit can stop when its error already reaches the incumbent block error.

Within a subset, find the sample farthest from its centroid. Two covariance power iterations estimate the principal axis. Project the samples onto it and use the extreme projections as endpoints. For modes 4 and 5, search all channel rotations and fit the independent scalar and colour planes. Mode 4 also searches both index selections.

Try both values of each stored p-bit. In mode 1 both endpoints in a subset share the bit. Quantize to the closest expanded endpoint code with the required parity. Assign each valid texel the palette entry with the smallest sum of squared errors. Refit the two endpoints by least squares with these indices fixed. Stop refinement at a singular system, zero error, or lack of improvement. Swap endpoint order and complement indices as needed for each anchor.

| Quality | Patterns fitted per partitioned mode | Maximum fits before quantized endpoint search |
|---|---:|---:|
| FAST | 1 | 1 |
| BALANCED (default) | 3 | 2 |
| BEST | All 64 (16 for mode 0) | 4 |

## Quantized endpoint search

For BEST in modes 4 and 5, the encoder also fits clusters whose component ranges span at most 32 codes. It places the centroid at each interior selector position in the lower half of the palette. A lookup gives the endpoint pair with the closest reconstructed byte, breaking ties toward a narrower interval. Endpoint reversal covers the upper half. The vector fit uses the same selector position for all of its channels. For a varying scalar plane, a second candidate maps its observed extrema to pairs of selector positions and chooses the quantized endpoints with the lowest error over the integer interval. Each candidate competes on actual per-texel squared error with the usual alpha constraints.

On fern, fitting every partition gave 53.886518 dB RGBA PSNR. Interior centroid candidates raised that to 54.406863 dB, and scalar interval candidates raised it to 54.409444 dB. The locked all-core median increased from 2.831118 to 2.942737 seconds on the M4 Max. The same-mode oracle compared all reference mode 4, 5 and 7 blocks before this search was added.

## Alpha, edges and reproducibility

R, G, B and nonconstant alpha each have unit weight. Under `PRESERVE`, only candidates for opaque blocks that reconstruct alpha 255 are admissible. On binary-alpha blocks, require the original alpha at every texel. Modes with implicit opaque alpha apply to opaque blocks. For `NONE`, every input alpha must be 255. Only RGB contributes to the error, and every decoded alpha must be 254 or 255. The cooker selects `NONE` for a decoded source without an alpha channel and `PRESERVE` otherwise. The two-argument `BlockSettings` constructor preserves alpha.

Mode 5 can represent binary alpha exactly in its independent plane. A solid block uses independent seven-bit RGB endpoint pairs at weight 21/64 and an exact eight-bit alpha endpoint.

Partial blocks give zero weight to positions outside the level. All sums, candidate orders and ties are local to one block. Each worker writes a disjoint range of output rows. The fixtures compare every decoded component with the pinned reference and record RGB PSNR and block SHA-256 for each crop and quality. [Fixture provenance](../src/test/resources/fixtures/README.md) · [Khronos BPTC specification](https://registry.khronos.org/DataFormat/specs/1.3/dataformat.1.3.html#BPTC) · [Direct3D BC7 format](https://learn.microsoft.com/en-us/windows/win32/direct3d11/bc7-format)
