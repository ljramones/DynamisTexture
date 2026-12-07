# DynamisTexture

DynamisTexture is the texture counterpart of MeshForge for the Dynamis engine. It turns source images
into GPU-ready textures. That means decoding them, generating mipmaps, compressing them to GPU block
formats and writing KTX2 containers.

It is a Layer 2 library, alongside MeshForge, DynamisGltf and Animis.

## Status

Version 0.2.1 decodes PNG (including Adam7 and 16-bit samples), resolves colour
declarations, and builds linear Q24 mip levels from read-only image views. Use
`ImageDecoders.decode(path, DecodeOptions.defaults())` to read pixels and colour metadata.
Pass `DecodeOptions.defaults().colorSpace(ColorSpace.LINEAR)` for an explicit interpretation even if colour metadata is unreadable. Stream input uses bounded native memory.
Generate linear-light mip levels with `MipGenerator.generate(image, MipSettings.defaults(), allocator)`.
Use `Quantize.toRgba8(chain, ColorSpace.SRGB)` to produce eight-bit levels; alpha stays linear.

Encode an RGBA8 level with `BlockEncoder.encode(image, BlockFormat.BC7, settings)`, using `BlockSettings.defaults()` for balanced search. Get its Vulkan format with `BlockEncoder.vkFormat(BlockFormat.BC7, image, settings.alphaPolicy())`. `BlockDecoder.decode(vkFormat, blocks, width, height)` also reads BC1–BC5. BC4 returns one channel and BC5 returns two, preserving signedness. Cook version 3 prefers narrower RGB565 endpoints when explicit BC1–BC3 fits have equal error. It builds linear RGBA32_Q24 mip levels with the same integer tables exposed by `MipGenerator.plan`. [Block layouts](docs/bc-formats.md)
RGBA8 levels can also use `BlockFormat.BC1`, `BC2` or `BC3`. BC1 preserves binary alpha, BC2 uses four bits per alpha and BC3 fits an interpolated alpha plane. [Colour encoder search](docs/bc-encoders.md#bc1-bc2-and-bc3-colour)

For linear one- or two-channel levels use `BlockFormat.BC4` or `BlockFormat.BC5`. The input layout selects UNORM or SNORM. BEST minimizes exact-fraction scalar error independently for each channel. [Scalar encoder search](docs/bc-encoders.md)

For HDR blocks, pass a linear `RGBA16_SFLOAT` image to `BlockEncoder.encode` with `BlockFormat.BC6H_UFLOAT` or `BC6H_SFLOAT`. Both decode to linear binary16 RGB with alpha one. [BC6H search levels](docs/bc-encoders.md#bc6h)

See the [BC7 encoder](docs/bc7-encoder.md) for quality levels and alpha guarantees.

Use `Ktx2Writer.write(texture, path)` to store RGBA8, BC1–BC5 or BC7 levels. To read a file without
copying its level data, call `Ktx2Reader.read(path, arena)` and keep the arena open while using
the texture. Set `DYNAMIS_TEXTURE_REQUIRE_KTX=true` to require KTX-Software 4.4.2 in local tests.

Build and run the checks with JDK 25 and `mvn -B clean verify` after installing the pinned
dynamis-parent 1.0.1 bundle. See the [roadmap](docs/dynamistexture-roadmap.md) and
[M3 work order](docs/dynamistexture-m3-work-order.md) for current acceptance criteria. The 0.3.0 development branch also reads Radiance RGBE through `ImageDecoders.decode`, returning linear `RGBA32_SFLOAT` pixels with alpha one. Exposure, colour correction and primaries are retained in `ImageMetadata.radianceDeclarations()`.

To build an HDR mip chain, pass the decoded image, `MipSettings` and a caller-owned allocator to `HdrMipGenerator.generate`. Use `HdrQuantize.encode(chain, VkFormat.R16G16B16A16_SFLOAT)` for binary16 level payloads. Binary32, R11G11B10 and RGB9_E5 are also available. [HDR arithmetic and format layout](docs/hdr-arithmetic.md)

## Cooking a PNG

```java
TextureCooker.cookFile(Path.of("leaves.png"), Path.of("leaves.ktx2"),
    CookSettings.defaults(CookSettings.Usage.COLOR_CUTOUT));
```

`TextureCooker` and `CookSettings` are in `org.dynamisengine.texture.cook`. The colour defaults use BALANCED BC7 and write a full mip chain. A source without an alpha channel may decode to alpha 254 or 255. A source with alpha keeps binary-alpha blocks exact. The native M4 Max comparison covers quality, alpha and encode time for all three quality levels. [M1 benchmark report](docs/benchmarks/bc7-2026-12-06.md)

## Material slots in 0.2.1

| Usage | AUTO storage |
|---|---|
| COLOR | BC7 with the decoded transfer |
| COLOR_CUTOUT | BC7 with alpha coverage preservation |
| NORMAL | BC5 UNORM for linear X and Y |
| DATA | BC4 UNORM for a one-channel source, otherwise linear BC7 |

```java
TextureCooker.cookFile(albedo, colourKtx, CookSettings.defaults(CookSettings.Usage.COLOR));
TextureCooker.cookFile(leaves, maskKtx, CookSettings.defaults(CookSettings.Usage.COLOR_CUTOUT));
TextureCooker.cookFile(normal, normalKtx, CookSettings.defaults(CookSettings.Usage.NORMAL));
TextureCooker.cookFile(roughness, scalarKtx, CookSettings.defaults(CookSettings.Usage.DATA));
```

Choose the `format` and `quality` components in an explicit `CookSettings` for BC1, BC2, BC3, signed scalar or vector data, BC7, or uncompressed RGBA8. [Material-slot and renderer contract](docs/material-slots.md)

## Planned scope

**Decode:** PNG, JPEG, Radiance HDR and OpenEXR.

**Process:**
- Mipmap generation.
- Normal-map handling.

**Encode:**
- BC1–BC7 block compression.
- ASTC block compression.

**Store:** KTX2 containers.

**Later:** tiles for virtual texturing.

## How it fits

| Task | Library |
|---|---|
| Cooking assets and deciding when to rebuild them | DynamisAssetPipeline, which calls DynamisTexture |
| Reading the images a glTF file references | DynamisGltf finds them; DynamisTexture decodes them |
| Uploading textures and managing GPU residency | DynamisGPU |
| Sampling and rendering | the Dynamis renderer |

## Coordinates

| | |
|---|---|
| Maven | `org.dynamisengine:dynamis-texture:0.2.1` |
| Java module | `org.dynamisengine.texture` |
| Requires | JDK 25, Maven 3.9+ |

Install the parent and texture Maven bundles with their included installers. To build a bundle of the current checkout locally, run `mvn -B clean verify` followed by `java tools/release/PackageRelease.java`.
The ZIP and `SHA256SUMS` are written to `target/release/`. [0.2.1 release notes and installation](docs/releases/0.2.1.md)

## License

Apache License 2.0, like the rest of Dynamis.
