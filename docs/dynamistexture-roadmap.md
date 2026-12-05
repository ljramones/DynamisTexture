# DynamisTexture roadmap

Status: Issued 2026-12-05. Turns [the charter](charter.md) into milestones. Each milestone gets its own
work order when the previous one closes. [M1 work order](dynamistexture-m1-work-order.md)

| | |
|---|---|
| Scope | The renderer-independent half from the charter: decode, image model, mipmaps, BC and ASTC encoding, KTX2 |
| Out of scope | DynamisLightEngine and DynamisGames, networking, and everything the charter says waits for the renderer rewrite |
| Implementer | Codex, one work order per milestone |
| Reviewer | Claude, against each work order |

## Owner decisions

Confirmed with the owner on 2026-12-05. They replace the charter's "Defaults to confirm" section.

| ID | Decision | What it means in practice |
|---|---|---|
| O1 | **Write our own decoders.** No ImageIO in `src/main`. | Order: PNG and Radiance HDR, then JPEG, then OpenEXR. Decoders use `java.base` only (`java.util.zip` supplies inflate). Tests may use ImageIO as an independent cross-check, because it is a separate implementation. |
| O2 | **Pure Java encoders, scalar first.** | Each encoder first lands as a correct scalar implementation, measured against its C++ reference. A Vector API path comes later, only where profiling shows it pays, and must produce byte-identical output to the scalar path. |
| O3 | **Java only.** | Everything written in this repository is Java: the library, tests, fixture generators, comparison tools and release packaging. Tools are programs run with the `java` launcher, not shell or Python scripts. GitHub Actions YAML is accepted. The only non-Java software allowed is external tools run as black boxes, never written by us, linked or shipped: bc7enc_rdo, Compressonator and astcenc (C++ encoder references), KTX-Software's `ktx validate`, and DynamisGPU's `scripts/with-benchmark-lock.py`. **Any other non-Java need goes to the owner before it is planned.** |

## Recommended structure

**One artifact, one module.** `org.dynamisengine:dynamis-texture`, Java module `org.dynamisengine.texture`.
Its POM's parent is `dynamis-parent` 1.0.1. The module requires only `java.base` until the speed milestone
(M4) adds `jdk.incubator.vector`.

**The pipeline.** Every texture follows the same path. Each stage is a public, separately testable API:

```
source bytes ─► decode ─► Image (pixel format + colour space, as stored)
             ─► working image (RGBA float, linear light)
             ─► mip chain (filter, alpha coverage, normal renormalization)
             ─► quantize (sRGB or linear encoding, per target format)
             ─► block encode (BC1–BC7, later ASTC)
             ─► KTX2
```

| Package | Owns | Arrives |
|---|---|---|
| `org.dynamisengine.texture.image` | `Image`, `PixelFormat`, `ColorSpace`, `TextureFormatException`, `DecodeLimits` | M1 |
| `org.dynamisengine.texture.decode` | `ImageDecoders` (picks the decoder from the file signature) and decode options | M1 (PNG), M3 (HDR), M5 (JPEG), M6 (EXR) |
| `org.dynamisengine.texture.mip` | `MipGenerator`, `MipSettings`, filters, edge modes, quantization to 8-bit | M1 |
| `org.dynamisengine.texture.bc` | BC encoders and decoders | M1 (BC7), M2 (BC1–BC5), M3 (BC6H) |
| `org.dynamisengine.texture.astc` | ASTC encoder and decoder | M7, M8 |
| `org.dynamisengine.texture.ktx2` | `Ktx2Writer`, `Ktx2Reader`, `Ktx2Texture`, the VkFormat table and DFD builder | M1 |
| `org.dynamisengine.texture.cook` | `TextureCooker`, `CookSettings`, `TextureUsage`, `COOK_VERSION` | M1 |
| `org.dynamisengine.texture.internal.*` | Format parsers, colour maths, block tables. Not exported. | M1 onwards |

### Rules for every milestone

- **Determinism.** Cooked bytes are a pure function of the input bytes, the settings and `COOK_VERSION`.
  They are identical across runs, thread counts and machines. Any transcendental function (`pow`,
  `exp`, `log`) whose result reaches output bytes uses `StrictMath`. Floating-point reductions run in a
  fixed order. When the Vector API arrives, this rules out `reduceLanes(ADD)` on floats, because its
  order is unspecified.
- **Hostile input.** Every parser checks counts and lengths against the remaining bytes and the
  configured limits before it allocates. It does size arithmetic in `long` or with `Math.*Exact`. It
  fails with `TextureFormatException`, which names the source. Every parser has a seeded
  structured-mutation fuzz test. These are MeshForge's R4 and R5 lessons, applied from day one.
- **External references.** Every piece is checked against something outside its own code, as the
  verification table below lists. A test that only compares the library with itself counts for round
  trips and determinism, nothing else.
- **Versioned output.** `COOK_VERSION` bumps whenever cooked bytes change, and a golden digest of the
  committed fixtures is appended with each bump. DynamisAssetPipeline's incremental cook stamps will
  depend on it (X1).
- **Quality gates from the start.** Checkstyle reports, SpotBugs fails on high priority, JaCoCo
  reports, and Javadoc fails on warnings, with real Javadoc on every exported member. MeshForge had to
  add these after the fact (review items D10a and D10b). Here they start in M1.
- **No preview features** unless a phase needs a preview API. None is planned. Class files compiled with
  `--enable-preview` run only on the JDK release that compiled them, and they force every consumer to
  pass `--enable-preview`.

## Milestones

| ID | Milestone | Ends when | Reference |
|---|---|---|---|
| **M1** | **PNG to BC7 KTX2** ([work order](dynamistexture-m1-work-order.md)) | A PNG cooks into a KTX2 file with a full sRGB-correct mip chain and BC7 blocks. `ktx validate` passes. BC7 quality and speed are reported against bc7enc_rdo. Release 0.1.0 is drafted. | PngSuite, `ktx validate`, bc7enc_rdo |
| M2 | Every LDR material slot | BC1, BC2, BC3, BC4 and BC5 encode and decode. Normal maps cook to BC5 and single-channel data to BC4, following the charter's slot defaults. `R8` and `RG8` image formats exist. | bc7enc_rdo (its BC1, BC3, BC4 and BC5 modes), Compressonator |
| M3 | HDR | Radiance HDR decodes. The float pipeline runs without clamping. KTX2 writes `R16G16B16A16_SFLOAT` and `R32G32B32A32_SFLOAT`. BC6H encodes and decodes, both unsigned and signed. | Compressonator for BC6H. HDR decoding against the RGBE formula and hand-built encodings. |
| M4 | Speed | Vector API and parallel paths for the BC encoders and the mip filters, byte-identical to scalar output. Targets are set from the M1–M3 reports. A JMH suite and a Java perf gate are in place. | bc7enc_rdo and Compressonator timings, under the benchmark lock |
| M5 | JPEG | Baseline and progressive Huffman JPEGs decode, including every common chroma subsampling and restart markers. Arithmetic coding, 12-bit samples and CMYK fail as `UNSUPPORTED`. EXIF orientation is reported, not applied. | ImageIO's JPEG reader in tests, with a stated tolerance (JPEG's inverse DCT is not bit-exact by specification) |
| M6 | OpenEXR | Scanline and tiled single-part files, and a chosen part of multipart files, decode with half, float and uint channels. Lossless codecs come first (NONE, RLE, ZIPS, ZIP, PIZ), then PXR24, B44, B44A, DWAA and DWAB. Deep data fails as `UNSUPPORTED`. | The OpenEXR sample images. **Owner decision needed first:** see open decision Q1. |
| M7 | ASTC LDR | All 2D block footprints from 4×4 to 12×12 encode and decode, with partitions, dual plane and every endpoint mode the quality levels need. | astcenc, PSNR and speed |
| M8 | ASTC HDR | HDR endpoint modes. | astcenc |

**Why this order.**
- The rewritten renderer starts on desktop Vulkan, and Apple Silicon also samples BC formats, so BC
  formats unblock it first.
- M1 proves the whole pipeline end to end on one encoder before more encoders are added.
- M2 completes the charter's slot defaults (BC7, BC5, BC4), and M3 adds the fourth (BC6H).
- M4 comes after three encoders exist. Their reports show where the Vector API pays, and the work is
  shared across encoders.
- The decoders follow owner decision O1: PNG, then HDR (M3), then JPEG (M5), then EXR (M6).
- ASTC comes last. It serves mobile and Apple targets, which the renderer does not need first.

**Release cadence.** Release 0.1.0 at the end of M1, so the Phase 16 BOM can pin a real version. After
that, release at the end of each milestone. Releases are GitHub assets only:
`dynamis-texture-<version>-maven.zip` containing `install.sh`, plus `SHA256SUMS`. A Java program
builds the bundle, and two builds must be byte-identical.

## Integration with the rest of Dynamis

| ID | Item | When | Notes |
|---|---|---|---|
| X1 | Texture cooking in DynamisAssetPipeline | After restructure Phase 12 merges | Reuse Phase 12's incremental cook stamp and manifest content digest. The stamp includes `CookSettings.identity()` and `COOK_VERSION`. The work happens in DynamisAssetPipeline and is coordinated with the restructure session. |
| X2 | glTF image references | After restructure Phase 13 releases DynamisGltf 1.0.0 | DynamisGltf finds the images (URI or bufferView bytes) and DynamisTexture decodes them from a `ByteBuffer`. Each glTF texture slot maps to a `TextureUsage` default. The renderer chooses the final formats. |
| X3 | GPU-accelerated encoding | Not planned | It must use DynamisGPU's compute API and never copy it. Compute kernels are shader code, not Java, so **under O3 this needs an owner conversation before it is planned.** |
| X4 | BOM | When 0.1.0 is published | Tell the owner, so restructure Phase 16 adds DynamisTexture to `dynamis-bom` and its layering check (Layer 2). |

## Waits for the renderer rewrite

These are unchanged from the charter:
- GPU upload, residency and streaming, which belong to DynamisGPU and MeshForge's streaming milestone;
- virtual-texture tiles;
- the final format for each material slot (we ship the defaults);
- runtime transcoding and supercompression, such as Basis Universal and Zstandard.

## Verification references

This extends the charter's table with the rows marked "added".

| Piece | Reference | Milestone |
|---|---|---|
| PNG decoding | PngSuite. Samples are cross-checked against ImageIO (added). | M1 |
| Colour space resolution | The PNG Third Edition chunk rules (cICP, iCCP, sRGB, gAMA, cHRM) and ITU-T H.273 code points (added) | M1 |
| Mipmaps | Analytic properties: mean preservation, sRGB midpoint, coverage, unit normals and filter frequency response (added) | M1 |
| KTX2 output | KTX-Software 4.4.2 `ktx validate --warnings-as-errors` | M1 |
| BC7 decoding | Bit-exact against bc7enc_rdo's decoded output (added) | M1 |
| BC encoding | bc7enc_rdo and Compressonator: PSNR, SSIM and speed | M1, M2, M4 |
| Radiance HDR decoding | The RGBE-to-float formula from Radiance's `colr_color`, and hand-built flat, old-RLE and new-RLE encodings (added) | M3 |
| BC6H encoding | Compressonator | M3 |
| JPEG decoding | ImageIO, with a stated tolerance (added) | M5 |
| EXR decoding | The OpenEXR sample images, plus a reference decoder for expected values (Q1) | M6 |
| ASTC encoding | Arm's astcenc: PSNR and speed | M7, M8 |

Record every fixture's source, license and SHA-256. A fixture whose license forbids committing it is
supplied at test time and reported as a skipped test when absent.

## Open decisions for later milestones

| ID | Question | Needed by | Recommendation |
|---|---|---|---|
| Q1 | The OpenEXR sample images do not include expected pixel values. What produces them? | M6 work order | Run OpenEXR's own command-line tools as one more approved black box under O3. The alternative is to accept self-consistency between compression codecs on the same image, which is weaker. |
| Q2 | Should a Vector API path be required for M4's targets, or only allowed? | M4 work order | Allowed. Each path must show a measured gain of at least 1.5× in JMH, or it is not merged. |
| Q3 | Should JPEG decoding apply EXIF orientation? | M5 work order | No. Report the orientation in the metadata. Textures are authored upright, and rotating them silently would break UV layouts. |
