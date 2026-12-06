# Unreleased

## PNG to KTX2

Use `TextureCooker.cookFile(input, output, settings)` to decode a PNG, generate a linear-light mip chain and write a KTX2 texture. Choose a material usage to preserve cut-out coverage, normalize tangent-space normals or process linear data. The default uses BC7 BALANCED. RGBA8 output and base-level-only cooking are also available. [Cook example](../../README.md#cooking-a-png)

Direct BC7 callers can select FAST, BALANCED or BEST and specify how to handle alpha. The cooker selects NONE for sources without an alpha channel and PRESERVE otherwise. Cook version 1 produces identical bytes across worker counts. [Encoder details](../bc7-encoder.md)

The native M4 Max comparison measures all three Java qualities against seven ISPC and five C++ reference levels on twelve 2K textures. [Quality and speed report](../benchmarks/bc7-2026-12-06.md)
