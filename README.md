# DynamisTexture

DynamisTexture will be the texture counterpart of MeshForge for the Dynamis engine. It turns source images
into GPU-ready textures. That means decoding them, generating mipmaps, compressing them to GPU block
formats and writing KTX2 containers.

It is a Layer 2 library, alongside MeshForge, DynamisGltf and Animis.

## Status

Planned, with no code yet. Texture processing currently lives inside the renderer's backends, which are
being rewritten. This library's roadmap and first work order will be written alongside that rewrite.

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

## Coordinates (planned)

| | |
|---|---|
| Maven | `org.dynamisengine:dynamis-texture` |
| Java module | `org.dynamisengine.texture` |
| Requires | JDK 25, Maven 3.9+ |

Releases will ship as GitHub release assets, not on Maven Central. Each release will have a Maven
repository bundle (`dynamis-texture-<version>-maven.zip`) with an `install.sh`, plus `SHA256SUMS`.
Consumers download the bundle, check its pinned SHA-256 and run `install.sh`.

## License

Apache License 2.0, like the rest of Dynamis.
