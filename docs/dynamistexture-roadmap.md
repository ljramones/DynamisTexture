# DynamisTexture roadmap: AAA-class textures in Java

Status: Issued 2026-12-05. It was extended the same day with the state-of-the-art milestones
(M9–M16), which the owner approved, and with GPU acceleration through DynamisGPU (O5, M17).
The owner approved O1–O5 and TD1–TD7 on 2026-12-05, and TD8, from the M1 chunk 3 review, on 2026-12-06.
[Charter](charter.md) · [M1 work order](dynamistexture-m1-work-order.md)

| | |
|---|---|
| Owner | Approves decisions and milestones, merges and releases |
| Implementer | Codex, through one work order per milestone |
| Reviewer | Claude, against the IDs and acceptance checks in this document |
| Yardsticks | bc7enc_rdo, Compressonator, astcenc, KTX-Software's `ktx validate`, and the further references in [Verification references](#verification-references), all run as black boxes under O3 |

## Goal

Make DynamisTexture the texture compiler that a AAA game can ship on, entirely in Java. It should
cover:
- decoding every common source format, with correct colour management;
- building mip chains that look right at a distance: in linear light, with preserved alpha coverage,
  normal maps that stay normalized, and specular anti-aliasing;
- encoding every GPU block format the engine targets (BC1–BC7, ASTC, ETC2) at the quality of the
  best open-source encoders;
- rate-distortion optimization and supercompression, so cooked textures are small on disk;
- writing KTX2, the renderer's only input.

**Quality:** equal to the reference encoders on PSNR, SSIM, MS-SSIM and FLIP, measured on the same
images with the same settings.

**Speed:** within 1.5–2× of the native reference on a single thread at equal quality, and faster
than it on wall-clock time with all cores. Mip generation and decoding should be limited by memory
bandwidth, not by computation. On the GPU, through DynamisGPU (M17), the same output should be
produced at a multiple of all-core CPU throughput, for large cooks and for runtime needs. The
[Performance targets](#performance-targets) table sets the figure for each item.

**What sets it apart:** Java engines can already call native encoders, so raw speed alone is not the
point. DynamisTexture wins by being pure Java and deterministic, and by being the one integrated
pipeline that takes a material's source images to compressed KTX2 in a single library. Its quality
and speed claims are measured, not asserted.

## Where it starts

At `8dbc836`, Phases 0–5 of M1 are merged, with 785 tests and none skipped:
- the image model, with explicit pixel formats and colour spaces;
- a PNG decoder that matches PngSuite and cross-checks against ImageIO, resolves colour chunks
  (including ICC classification), and is hardened against hostile files;
- mip generation in linear light, with box and Kaiser filters, three edge modes, alpha weighting,
  alpha-coverage preservation and normal renormalization;
- a KTX2 reader and writer that pass `ktx validate --warnings-as-errors`;
- an eight-mode BC7 encoder and decoder. At `BEST`, the encoder trails bc7e.ispc's highest level by
  0.18 dB on average, at 7.4× its single-thread time, and keeps binary alpha exact where bc7e.ispc
  does not ([report](benchmarks/bc7-2026-12-06.md));
- a PNG-to-KTX2 cooker with material usages and byte-identical output for any worker count.

M1 shipped as [0.1.0](https://github.com/ljramones/DynamisTexture/releases/tag/v0.1.0) on 2026-12-06.

## Principles

1. **Pure Java (O3).** The published library has no native code. Native tools only verify it: they
   run as black boxes, and are never written by us, vendored, linked or shipped.
2. **Determinism.** Cooked bytes are a pure function of the input bytes, the settings and
   `COOK_VERSION`. They are identical across runs, thread counts and machines:
   - use `StrictMath` wherever a result reaches output bytes;
   - run floating-point reductions in a fixed order (never `reduceLanes(ADD)` on floats).
3. **Measured against references.** Every item with a reference counterpart is compared with it for
   both quality and speed, on the TOOL-1 corpus. The output goes into the pull request.
4. **Hostile input.** Every parser checks counts and lengths before it allocates, and fails with
   `TextureFormatException`, which names the source. Each parser has a seeded mutation fuzz test,
   plus coverage-guided fuzzing from TOOL-3.
5. **Versioned output.** `COOK_VERSION` bumps whenever cooked bytes change, and a golden digest is
   appended with each bump.
6. **Guard values only improve.** Quality and speed figures recorded in `perf/baseline.csv` may only
   get better. A regression stops the phase and goes to the owner.
7. **Quality gates from day one:**
   - Checkstyle reports, and the count must not rise;
   - SpotBugs fails on high priority;
   - JaCoCo reports;
   - Javadoc runs with `failOnWarnings`.
8. **Subsystem boundaries:**
   - DynamisTexture builds and encodes textures, and defines their layouts.
   - DynamisAssetPipeline decides what to cook and when.
   - DynamisGPU owns upload, residency, streaming and GPU compute. Texture GPU kernels live in its
     `dynamis-gpu-texture` connector (M17), and DynamisTexture itself never depends on DynamisGPU.
   - The renderer chooses each material slot's final format.
   - DynamisSky consumes the environment maps that M12 produces.

## Decisions

| ID | Decision | Detail | Owner |
|---|---|---|---|
| O1 | **Write our own decoders.** No ImageIO in `src/main`. | Decoders use `java.base` only. Tests may use ImageIO as an independent cross-check. | OK 2026-12-05 |
| O2 | **Pure Java encoders, scalar first.** | Each encoder first lands as a correct scalar implementation measured against its reference. Vector API paths follow where profiling shows they pay, and must produce byte-identical output. | OK 2026-12-05 |
| O3 | **Java only. Native code verifies, never ships.** | Everything written in this repository is Java, apart from CI YAML and the `install.sh` that the release format requires. External C/C++ tools are allowed only to verify the Java implementation, and only as black boxes. Anything else non-Java goes to the owner first. Pure Java does not mean CPU only: GPU work goes through DynamisGPU (O5). | OK 2026-12-05 |
| O4 | **On-disk supercompression and rate-distortion optimization are in scope.** | KTX2 zlib (scheme 3) and Zstandard (scheme 2), plus RDO encoding (M10). Runtime transcoding, such as Basis Universal and UASTC, still waits for the renderer rewrite. | OK 2026-12-05 |
| O5 | **GPU acceleration goes through DynamisGPU.** | DynamisGPU, the engine's Java GPU library used by other Dynamis systems, is the GPU path for texture work: mip generation, block encoding, rate-distortion search, environment prefiltering and metrics (M17). It follows DynamisGPU's conventions: a connector module, kernels built by `dynamis-gpu-shaders`, and native Metal and Vulkan backends. There are no other GPU paths, such as CUDA or a separate Java-to-GPU compiler. | OK 2026-12-05 |
| TD1 | Zstandard codec | Write our own pure-Java decoder and encoder (RFC 8878), with no third-party dependency. Frames must interoperate with the reference `zstd` in both directions. | OK 2026-12-05 |
| TD2 | Threading | The common `ForkJoinPool` by default, or an `Executor` the caller supplies, as MeshForge decided in RD7. This replaces M1's pool per call, in M4. Output is byte-identical for any thread count. | OK 2026-12-05 |
| TD3 | Working colour space | Linear light with Rec.709/sRGB primaries by default. Rec.2020 and ACEScg are opt-in from M15. Out-of-gamut colours are clipped, and the clip count is reported. | OK 2026-12-05 |
| TD4 | Specular anti-aliasing method | Raise GGX roughness at each mip from the length of the filtered normal (a von Mises–Fisher, Toksvig-style estimate), in the renderer's roughness convention. On by default when a material's normal and roughness maps are cooked together. M11 fixes the exact formula with the renderer. | OK 2026-12-05 |
| TD5 | Ownership of environment prefiltering | DynamisTexture provides deterministic offline functions for GGX specular prefiltering and spherical-harmonic irradiance. DynamisSky and the renderer decide when to call them and with what parameters. Prefiltering at runtime stays the renderer's job. | OK 2026-12-05 |
| TD6 | Release numbering | 0.x at the end of each milestone. 1.0.0 when the desktop AAA set (M1–M4, M9–M12 and M17) is complete. | OK 2026-12-05 |
| TD7 | GPU placement and output contract | **Placement:** a `dynamis-gpu-texture` connector inside DynamisGPU that depends on `dynamis-texture`, as `dynamis-gpu-noise` depends on fastnoiselitenouveau. DynamisTexture stays GPU-free, so it remains complete on the CPU for headless tools and GitHub-hosted CI. **Contract:** each GPU kernel meets DynamisGPU's "exact against a named CPU reference" bound, producing byte-identical output to DynamisTexture's CPU path at the same settings. Cooks are then reproducible whichever device ran them. A kernel that cannot be exact gets its own settings identity, so its output never shares a cache entry with CPU output, and it is limited to previews and runtime encoding. **Precedent:** MeshForge's RD4 and CLOD-4 use the same split. MeshForge supplies the CPU reference, DynamisGPU implements the kernels in its own repository, and a DynamisGPU test proves its output matches that reference. | OK 2026-12-05 |
| TD8 | Block-compressed alpha when the source has none | **Sources without an alpha channel:** the encoder treats alpha as unused. It may decode alpha as 254 or 255, and doesn't count alpha error. That is what bc7e.ispc does, and it frees mode 6's p-bits for colour. **Sources with an alpha channel:** they keep exact guarantees. Opaque blocks decode to 255, and blocks whose alpha is only 0 and 255 keep it exactly, which bc7e.ispc does not do. **Renderers** take opacity from the material, not from sampling the alpha of a texture cooked without alpha. **Gain** on the M1 corpus, with the M1 search: 0.14 dB mean on the four albedo maps (0.44 dB on painted metal), and 0.54 dB and 4.7 dB on the two roughness maps. Normal maps were unchanged. The same rule applies to later block formats that store alpha. [Chunk 3 review](dynamistexture-m1-chunk3-review.md) | OK 2026-12-06 |

## Milestones

M1–M8 keep their original IDs, because the M1 work order cites them. Execution follows the order
listed after the table, not the numbers.

| ID | Milestone | Items | Size | Depends on |
|---|---|---|---|---|
| **M1** | PNG to BC7 KTX2 ([work order](dynamistexture-m1-work-order.md)) | Phases 0–6 | L | — |
| M2 | Every LDR material slot ([work order](dynamistexture-m2-work-order.md)) | BC-1–BC-6 | M | M1 |
| M3 | HDR | HDR-1–HDR-4 | L | M1 |
| M4 | Speed | PERF-1–PERF-5 | L | M2, M3, M9; TD2 |
| M5 | Source formats I | SRC-1–SRC-3 | M | M1 |
| M6 | OpenEXR | EXR-1–EXR-3 | L | M3 |
| M7 | Mobile formats: ASTC LDR, ETC2 and EAC | ASTC-1–ASTC-3, ETC-1–ETC-2 | L | M4 |
| M8 | ASTC HDR | ASTC-4 | M | M3, M7 |
| M9 | Perceptual quality | PQ-1–PQ-3 | M | M2 |
| M10 | Rate-distortion optimization and supercompression | RDO-1–RDO-4 | L | M4, M9; O4, TD1 |
| M11 | Material cooking | MAT-1–MAT-5 | L | M2, M9; TD4 |
| M12 | Environment maps and texture shapes | ENV-1–ENV-5 | L | M3; TD5 |
| M13 | Content analysis and quality targets | AUTO-1–AUTO-3 | M | M9, M10 |
| M14 | Source formats II | SRC-4–SRC-6 | M | M5 |
| M15 | Colour management | CM-1–CM-3 | M | M5; TD3 |
| M16 | Scale and tooling | SCALE-1–SCALE-4 | L | M4 |
| M17 | GPU acceleration through DynamisGPU (parallel track) | GPU-1–GPU-5 | L | GPU-1 on M1; GPU-2 on M2 (BC-6); GPU-3 on M9; O5, TD7; DynamisGPU 2.0.0 (restructure Phase 16) |

**Execution order:** M1, M2, M3, M9, M4, M10, M11, M12, M5, M6, M13, M14, M15, M7, M8, M16.

**M17 runs in parallel,** in a DynamisGPU session:
- GPU-1 (the connector) can start when M1 closes and DynamisGPU 2.0.0 is available.
- GPU-2 (mipmaps) needs M2's integer mip arithmetic (BC-6), released in 0.2.0.
- GPU-3 (block encoding) starts when M9 closes.
- GPU-4 follows GPU-3, and GPU-5 items arrive with the milestones they accelerate.

The tooling items (TOOL-1–TOOL-3) grow alongside everything.

**Why this order:**
- **M1–M3** cover every format the desktop renderer samples: BC1–BC7 and BC6H.
- **M9 comes before M4,** because the error metric is the encoder's inner loop. It should be
  settled before that loop is vectorized.
- **M17 depends on settled output, not on CPU speed.** GPU kernels must reproduce the CPU path's
  bytes (TD7), and M4 never changes bytes (PERF-2). So GPU work can start as soon as each output is
  final:
  - the mip generator's output becomes final, and repeatable on any GPU, with M2's integer arithmetic
    (BC-6). M1's double-precision arithmetic cannot be repeated on Apple GPUs, which have no
    double precision;
  - the encoders' output becomes final only after M9 changes their default error metric. Starting
    GPU encoders earlier would mean redoing them.
- **M4 measures the CPU and the GPU together,** and sets both sets of targets.
- **M4 and GPU-3 come before M10,** because rate-distortion optimization multiplies encoding work. It
  should build on fast kernels on both the CPU and the GPU.
- **M11 and M12** add what makes textures look right in a modern renderer: specular anti-aliasing
  and image-based lighting.
- **Source breadth comes next** (M5, M6, M14 and M15). JPEG and TGA come early, because they are
  common in photo-sourced and game art.
- **The mobile formats (M7 and M8)** come last, because the renderer starts on desktop.
- **M16's provenance item (SCALE-3)** may be pulled forward when DynamisAssetPipeline integration
  (X1) begins.

The desktop AAA set (M1–M4, M9–M12 and M17) ends with release 1.0.0 (TD6).

---

## Tooling

**TOOL-1. Benchmark corpus.**
- A manifest (`tools/corpus/corpus.tsv`) with a URL, license, SHA-256 and category for each image. A
  Java program verifies the checksums. Downloads are manual, and nothing large is committed.
- **Categories:**
  - albedo;
  - alpha cut-outs and smooth alpha;
  - tangent-space normal maps;
  - roughness, metallic and occlusion data;
  - UI and text;
  - HDR environments;
  - photogrammetry sources at 8K;
  - one 16K source for scale.
- Sources are CC0 (Poly Haven and ambientCG) unless the license table says otherwise.
- **Acceptance:** every checksum verifies, and the README lists every license.

**TOOL-2. `texture-compare`.**
- Generalizes M1's `bc7-compare` into one Java tool with a mode for each encoder:
  - `bc7`, against bc7enc_rdo;
  - `bc1` to `bc5`, against bc7enc_rdo and Compressonator;
  - `bc6h`, against Compressonator;
  - `astc`, against astcenc;
  - `etc`, against etc2comp;
  - `rdo`, against bc7enc_rdo's RDO mode, with sizes after zlib and `zstd`.
- **Metrics:**
  - PSNR and SSIM;
  - MS-SSIM and FLIP (PQ-1);
  - angular error for normal maps;
  - mPSNR and log-RMSE for HDR;
  - coverage after encoding, for cut-outs;
  - size after supercompression;
  - single-thread and all-core time.
- A determinism checker compares output digests at 1, 2 and 8 threads and at all cores.
- **Acceptance:** each mode runs on the corpus and prints both encoders side by side.

**TOOL-3. Continuous tracking.**
- A JMH suite and `perf/baseline.csv`, with a Java perf-gate program run on the M4 Max under the
  benchmark lock.
- Quality guard rows (PSNR, SSIM and FLIP for each encoder and level) sit beside the timing rows.
- Coverage-guided fuzzing (Jazzer) of every decoder and the KTX2 reader, run nightly on GitHub-hosted
  Linux. Jazzer is a verification tool, allowed under O3.
- **Acceptance:** the gate passes twice in a row, and the fuzzing job records its coverage.

## M2. Every LDR material slot

**Done.** [0.2.0](https://github.com/ljramones/DynamisTexture/releases/tag/v0.2.0) released 2026-12-07 from `ef2bb9a`; [chunk 4 review](dynamistexture-m2-chunk4-review.md).

**0.2.1 publication (CR32).** GitHub listed `v0.2.1` at `616037d` as the latest release, published 2026-12-07T16:14:46Z. Both assets returned HTTP 200 on an independent anonymous download. Their SHA-256 digests matched GitHub’s release metadata, and `shasum -a 256 -c SHA256SUMS` verified the ZIP. [Public release](https://github.com/ljramones/DynamisTexture/releases/tag/v0.2.1) · [Patch review](dynamistexture-0.2.1-review.md)

| Public asset | Bytes | SHA-256 |
|---|---:|---|
| `dynamis-texture-0.2.1-maven.zip` | 4,605,569 | `68032d8885615585b81430a963d49f38d1d775ec2593e43be94b84a0ce737082` |
| `SHA256SUMS` | 98 | `4a95f9d9f6c5688fc900dcc9edf1ec308b15439292a45eb7374e5e0330d55f99` |

**BC-1. BC1.**
- Both four-colour mode and three-colour mode with 1-bit alpha.
- Endpoints are refined by least squares, and the effort levels match BC7's.
- **Reference:** bc7enc_rdo's BC1 mode and Compressonator.
- **Acceptance:** RGB PSNR within 0.1 dB of the better reference at its highest quality.

**BC-2. BC2 and BC3.**
- Colour blocks like BC1's, always in four-colour mode.
- BC2 stores explicit 4-bit alpha. BC3 stores alpha in a BC4-style block.

**BC-3. BC4 and BC5, UNORM and SNORM.**
- Use exhaustive endpoint search at the highest level, because the block space allows it.
- **Acceptance:** error at or below the reference's error on every corpus image.

**BC-4. Slot defaults.**
- Add `R8` and `RG8` image formats.
- `NORMAL` cooks to BC5, storing X and Y. The renderer reconstructs Z as `sqrt(1 − x² − y²)`, and
  the convention is documented.
- Single-channel `DATA` cooks to BC4, and `COLOR` keeps BC7. BC1 is an opt-in when size matters
  more than quality.
- Bump `COOK_VERSION`.

**BC-5. Decoders for all of BC1–BC5.**
- Follow the Direct3D 11 functional specification's interpolation formulas.
- BC1–BC5 decoding is not bit-exact across GPU vendors, so comparisons with references use the
  specification's tolerance. BC6H and BC7 stay bit-exact.

**BC-6. Mip arithmetic a GPU can repeat exactly** (added 2026-12-06, owner decision).
- LDR mip generation moves from `double` to integer fixed point, specified in `docs/mip-arithmetic.md`
  and exposed as a `MipPlan` that a GPU uploads.
- **Why:** Apple GPUs have no double precision, and DynamisGPU documents device division and square
  roots as not correctly rounded. Only integer kernels match exactly on every device, and GPU-2 must.
- **Acceptance:** every quantized value is within 1 of M1's double-precision output, and per-texel
  code contains no floating point. `COOK_VERSION` goes to 2 with M2's other changes.

## M3. HDR

**HDR-1. Radiance HDR decoder.**
- RGBE with flat, old-RLE and new-RLE scanlines, and all eight orientation strings.
- XYZE fails as `UNSUPPORTED`.
- Uses the `colr_color` reconstruction, with the +0.5 offset.

**HDR-2. Float pipeline.**
- No clamping. Negative values are kept, but HDR colour inputs fail on NaN and infinity with a named
  error.
- Floating-point formats run through the Kaiser filter without clamping.

**HDR-3. Float and packed KTX2 formats.**
- `R16G16B16A16_SFLOAT`, `R32G32B32A32_SFLOAT`, `B10G11R11_UFLOAT_PACK32` and
  `E5B9G9R9_UFLOAT_PACK32`, each with correct rounding to its encoding.
- **Acceptance:** `ktx validate` passes, and rounding is exact against a reference conversion of
  every half-float value.

**HDR-4. BC6H, UF16 and SF16.**
- All 14 modes, with partitions and transformed endpoints.
- The decoder is bit-exact.
- **Reference:** Compressonator.
- **Acceptance:** mPSNR and log-RMSE equal to or better than Compressonator's highest quality on
  the HDR corpus.

## M4. Speed

**PERF-1.** Use TOOL-3 to profile every encoder level and the mip and decode paths. The report says
where time goes before anything is optimized. It also includes the M17 GPU paths that have landed,
so the CPU and GPU targets are set from one measurement.

**PERF-2. Vector API kernels** for the paths that dominate: endpoint fitting, index selection, error
evaluation, mip filtering and colour conversion.
- Each kernel has a scalar twin, and a test requires byte-identical output from both on the corpus.
- A kernel merges only with a JMH gain of at least 1.5×.
- The module adds `requires jdk.incubator.vector`.

**PERF-3. Threading (TD2).**
- The common pool by default, or a caller-supplied `Executor`.
- Encoding is block-parallel with fixed work partitions.
- **Acceptance:** at least a 6× speed-up on 8+ cores, with identical bytes at every thread count.

**PERF-4. Memory.**
- Peak mip-generation memory falls from about 2.4× to at most 1.5× the float base level. Free each
  intermediate level as soon as the next is built, and filter tiles in place.
- Decoding allocates once for the result.

**PERF-5.** Meet the [Performance targets](#performance-targets) rows marked M4, or report each miss
under the guard-value principle.

## M5. Source formats I

**SRC-1. JPEG.**
- Baseline and progressive Huffman, all common chroma subsampling, and restart markers.
- Apply the ICC profile (APP2) and Adobe transform flags (APP14). EXIF orientation is reported, not
  applied (Q3).
- Arithmetic coding, 12-bit samples and CMYK fail as `UNSUPPORTED`.
- **References:**
  - bit-exact with libjpeg-turbo's `djpeg` using its accurate integer IDCT and default upsampling;
  - ImageIO as a second cross-check.

  Keep the Independent JPEG Group attribution if the IDCT is derived from theirs.

**SRC-2. TGA.**
- Uncompressed and RLE; colour-mapped; 15-, 16-, 24- and 32-bit; origin and alpha bits; the TGA 2.0
  extension area.
- **Reference:** ImageMagick, as a black box.

**SRC-3. Speed.** On the 2048×2048 corpus, decoding is at least as fast as ImageIO for both JPEG and
PNG, on one thread.

## M6. OpenEXR

**EXR-1. Lossless codecs.** Scanline and tiled single-part files with half, float and uint channels,
using NONE, RLE, ZIPS, ZIP and PIZ.

**EXR-2. Lossy codecs:** PXR24, B44, B44A, DWAA and DWAB.

**EXR-3. Structure.**
- Read a selected part of a multipart file. Read every level of mipmapped and ripmapped tiled files.
- Map channels: R, G and B, Y with RY and BY, and A.
- Deep data fails as `UNSUPPORTED`.
- **Reference:**
  - the OpenEXR sample images;
  - expected values from OpenEXR's own tools, as a black box under O3, which settles the former
    question Q1.
- **Acceptance:**
  - lossless codecs are bit-exact;
  - lossy codecs match OpenEXR's decoder exactly.

## M7. Mobile formats: ASTC LDR, ETC2 and EAC

**ASTC-1. ASTC LDR encoder.**
- All 14 2D footprints, from 4×4 to 12×12.
- Partitions 1–4, dual plane, and every endpoint mode the quality levels need.
- **Reference:** astcenc, with presets from `-fastest` to `-exhaustive`.
- **Acceptance:** PSNR within 0.1 dB of astcenc at the matching preset, in at most 2× its
  single-thread time.

**ASTC-2. ASTC decoder.** Bit-exact against astcenc's decompressor in LDR and sRGB modes.

**ASTC-3. ASTC KTX2 formats**, with their DFDs, all passing `ktx validate`.

**ETC-1. ETC2 and EAC.**
- RGB, RGB with 1-bit alpha, RGBA (with EAC alpha), R11 and RG11.
- **Reference:** etc2comp for quality and etcpak for speed.

**ETC-2. ETC2 and EAC decoders,** bit-exact with the Khronos specification.

## M8. ASTC HDR

**ASTC-4.** HDR endpoint modes for encoding and decoding.
- **Reference:** astcenc in its HDR modes.
- **Acceptance:** mPSNR within 0.1 dB of astcenc at the matching preset, with decoding bit-exact to
  FP16.

## M9. Perceptual quality

**PQ-1. Metrics in Java:** MS-SSIM, and FLIP in its LDR and HDR forms.
- **References:**
  - NVIDIA's FLIP tool (BSD-3);
  - libvmaf for MS-SSIM.
- **Acceptance:** our values agree with each reference within 1e-4 on the corpus.

**PQ-2. Perceptual error modes for the LDR encoders:**
- `UNIFORM`, the M1 behaviour;
- `PERCEPTUAL`, which weights by luma and masks by local contrast;
- `LINEAR_LIGHT`, which measures error after decoding sRGB.

The default becomes `PERCEPTUAL` for `COLOR`. Bump `COOK_VERSION`.

**PQ-3. Normal maps.**
- BC5, BC7 and ASTC minimize the angular error of the rebuilt unit normal, not channel error.
- **Acceptance:** mean and 99th-percentile angular error at or below the best reference on the
  normal-map corpus.

## M10. Rate-distortion optimization and supercompression

**RDO-1. RDO for BC1–BC7.**
- A lambda trades PSNR or FLIP against compressed size. Block choices favour repeated byte patterns
  across neighbouring blocks.
- **Reference:** bc7enc_rdo with `-z`.
- **Acceptance:** at the same quality loss, our zlib-compressed and `zstd`-compressed sizes are at
  most 1.05× bc7enc_rdo's, using the same compressor and settings on both outputs.

**RDO-2. KTX2 supercompression scheme 3 (zlib)**, through `java.util.zip`.
- **Acceptance:**
  - `ktx validate` passes;
  - KTX-Software reads our files, and we read its zlib files.

**RDO-3. Zstandard codec (TD1).**
- Decoder first, then an encoder with levels.
- **Reference:** the `zstd` CLI. Frames must interoperate both ways and survive fuzzing.
- **Acceptance:**
  - compression ratio within 2% of `zstd` at each matched level;
  - decoding within 1.5× of `zstd -b` throughput on one core.

**RDO-4. Reading supercompressed KTX2.** Decompress each level as a stream, bounded by the limits.
The `levelIndex` uncompressed lengths are checked.

## M11. Material cooking

**MAT-1. Material cook API.** Cook a material's textures together (base colour, normal, roughness,
metallic, occlusion and emissive) with shared settings and one identity.

**MAT-2. Specular anti-aliasing (TD4).**
- Build roughness mips from the normal variance lost at each level.
- **Acceptance:** on synthetic bumpy surfaces, specular highlight energy and peak at coarse levels
  are within 10% of a supersampled ground truth. The ground truth is integrated numerically in Java,
  by code separate from the cooker.

**MAT-3. Channel packing and swizzles.**
- For example, occlusion, roughness and metallic packed into one texture, with per-channel colour
  space and filtering.
- Packed data never uses alpha weighting.

**MAT-4. UV-island padding.**
- Fill pixels outside UV islands, given a mask or alpha, from coarser mip levels (push-pull).
- **Acceptance:** no background colour reaches an island at any mip level, and island interiors are
  bit-identical.

**MAT-5. Slot presets** for the glTF PBR slots. Each preset has a stable identity for DynamisAssetPipeline's cook stamps.

## M12. Environment maps and texture shapes

**ENV-1. KTX2 cubemaps, arrays and 3D textures.** Faces, layers and depth in both the writer and the
reader, all passing `ktx validate`.

**ENV-2. Equirectangular-to-cubemap conversion,** with filtered sampling at each face texel's solid
angle.

**ENV-3. Seam-aware cubemap mip filtering.** Kernels cross face edges, so no seams appear at any
level.

**ENV-4. GGX specular prefiltering** for the split-sum approximation.
- Use filtered importance sampling with a deterministic Hammersley sequence, producing one roughness
  level per mip.
- **References:**
  - brute-force Monte Carlo integration in Java, as an independent code path;
  - Filament's `cmgen`, as a black box.
- **Acceptance:** relative error within 1% of the brute-force result.

**ENV-5. Spherical-harmonic irradiance (9 coefficients).**
- **Acceptance:** within 0.5% of a numerical integration of the cubemap.

## M13. Content analysis and quality targets

**AUTO-1. Analysis.** Classify each texture:
- alpha: none, 1-bit or smooth;
- grayscale content;
- constant or unused channels;
- likely normal maps, from the distribution of vector lengths and the blue channel;
- dynamic range.

**AUTO-2. Automatic format choice within slot defaults.** For example, opaque colour cooks to BC1
when BC1 meets the quality target, and to BC7 otherwise.

**AUTO-3. Encoding to a target.**
- Given a quality target (PSNR, FLIP or angular error), search the effort level and lambda for the
  smallest or fastest result that meets it.
- **Acceptance:** every corpus image meets its target, and the report lists the chosen settings.

## M14. Source formats II

**SRC-4. TIFF:**
- 8-, 16- and 32-bit float samples;
- strips and tiles;
- no compression, PackBits, LZW and Deflate, with predictors.
- **References:** ImageIO's TIFF plugin, and libtiff's tools where ImageIO lacks support.

**SRC-5. DDS input:** the legacy and DX10 headers, BC1–BC7, and uncompressed formats. This lets
existing assets be re-cooked.

**SRC-6. The PSD composite image:** 8-, 16- and 32-bit RGB and grayscale, raw and RLE. Layers are
ignored.
- **Reference:** ImageMagick.

## M15. Colour management

**CM-1. ICC transforms.**
- Matrix/TRC and LUT-based (A2B) profiles, versions 2 and 4, are converted to the working space with
  relative colorimetric intent.
- Today's "`UNSUPPORTED` unless overridden" for non-sRGB profiles becomes a conversion.
- **Reference:** LittleCMS's `transicc`, as a black box.
- **Acceptance:** within 1/1023 per channel.

**CM-2. Wide-gamut working spaces (TD3):** Rec.2020 and ACEScg, with the gamut-clip report.

**CM-3. PQ and HLG transfer functions** through cICP, for HDR sources.

## M16. Scale and tooling

**SCALE-1. Out-of-core tiled processing.**
- Decode, filter and encode in tiles with halos.
- **Acceptance:**
  - a 32K×32K RGBA8 source cooks to BC7 with `-Xmx1g` and at most 2 GiB of native memory;
  - output is byte-identical to the in-memory path wherever both can run.

**SCALE-2. Command-line tool,** as a separate small `dynamis-texture-tool` artifact, so that the
library stays lean.

**SCALE-3. Settings files and provenance.**
- Cook settings files.
- KTX2 key/value entries recording the source SHA-256, the settings identity and `COOK_VERSION`.
  DynamisAssetPipeline's incremental cooking (X1) reads these.

**SCALE-4. Fuzzing.** Jazzer coverage for every decoder (TOOL-3) runs nightly. Each finding gets a
regression fixture.

## M17. GPU acceleration through DynamisGPU

The work happens in the DynamisGPU repository, run by a DynamisGPU session in parallel with this
roadmap, and is coordinated with DynamisGPU's roadmap. That roadmap already lists "texture upload and
streaming hooks for DynamisTexture".
- **Timing:**
  - GPU-1 can start when M1 closes and DynamisGPU 2.0.0 is available;
  - GPU-2 starts when M2 ships 0.2.0, with integer mip arithmetic (BC-6);
  - GPU-3 starts when M9 closes;
  - GPU-4 follows GPU-3.
- **Briefs:** this roadmap's reviewer writes each GPU item's brief, covering the CPU reference,
  corpus and acceptance checks, as an input to DynamisGPU's own work order.
- **Releases:** the connector ships in DynamisGPU's releases.

DynamisTexture supplies:
- the CPU reference;
- the formats and settings identities;
- the conformance corpus.

**GPU-1. Connector and conformance harness (TD7).**
- Add a `dynamis-gpu-texture` module that depends on `dynamis-gpu-api` and `dynamis-texture`.
- Every kernel has a conformance test: GPU output is byte-identical to DynamisTexture's CPU output
  on the TOOL-1 corpus and on synthetic edge cases.
- These run in DynamisGPU's existing CI lanes: native Metal and MoltenVK on the Apple runner, and
  Vulkan on lavapipe.
- **Acceptance:** the harness fails on any one-byte difference, which is shown by a planted
  mismatch.

**GPU-2. Mip generation on the GPU.**
- `BOX` and `KAISER`, every edge mode, alpha weighting, coverage preservation and normal
  renormalization.
- Implement M2's integer specification (`docs/mip-arithmetic.md`) from the `MipPlan` that
  DynamisTexture builds. Every table, including the sRGB conversions, comes from the plan, so no
  device function reaches output bytes.
- **Acceptance:**
  - byte-identical to `MipGenerator` (0.2.0 or later), on Metal, MoltenVK and lavapipe;
  - at least 50% of the device's measured memory bandwidth for 4K and larger sources.

**GPU-3. Block encoding on the GPU:** BC1–BC5 and BC7 at every quality level, then BC6H with M3's
encoder.
- **Acceptance:**
  - byte-identical to the CPU encoder at the same settings;
  - throughput targets as in [Performance targets](#performance-targets).

  A kernel that cannot be exact follows TD7's separate-identity rule, and the PR says why.

**GPU-4. A pipeline that stays on the device.**
- Upload the decoded source once, then generate mips and encode on the GPU. Read back the blocks for
  KTX2, or hand them straight to DynamisGPU residency for runtime use.
- A batch API overlaps transfers with compute when cooking many textures.
- **Acceptance:** end-to-end cooks of the corpus are byte-identical to the CPU cooker, with the
  timing breakdown (upload, compute, readback) reported.

**GPU-5. Later GPU paths,** each added with its milestone and only where it pays, measured against
the CPU path:
- the rate-distortion search (M10);
- GGX prefiltering and spherical-harmonic irradiance (M12), a natural fit for the GPU;
- FLIP and MS-SSIM evaluation (M9, TOOL-2);
- ASTC (M7).

Runtime encoding, such as compressing runtime virtual-texture tiles every frame, is added when the
renderer rewrite asks for it.

## Performance targets

These are provisional until the M1 report (T2) gives the first measured baseline. Measure on the M4
Max under the benchmark lock, recording the machine and JDK. "×" means our time divided by the
reference's time at equal or better quality, on one thread unless stated.

| Measure | Today | Target | Milestone |
|---|---|---|---|
| BC7 vs bc7e.ispc, one thread | M1 report | ≤ 2× by M2, ≤ 1.5× by M4 | M1, M4 |
| BC1–BC5 vs bc7enc_rdo | — | ≤ 1.5× | M4 |
| BC6H vs Compressonator | — | ≤ 1×, with equal or better mPSNR | M3, M4 |
| ASTC vs astcenc at the matching preset | — | ≤ 2× | M7 |
| All cores | — | ≥ 6× speed-up on 8+ cores; faster than the reference on one thread | M4 |
| Mip generation, all cores | — | ≥ 50% of measured memory-copy bandwidth | M4 |
| PNG decoding vs ImageIO | 0.88× throughput (tiny files) | ≥ 1× on the 2048×2048 corpus | M5 |
| JPEG decoding vs ImageIO | — | ≥ 1× | M5 |
| Zstandard decoding vs `zstd -b` | — | ≤ 1.5× | M10 |
| RDO size vs bc7enc_rdo `-z` | — | ≤ 1.05× at the same quality loss | M10 |
| Peak mip memory | ~2.4× the float base | ≤ 1.5× | M4 |
| Largest source | Limited by memory | 32K×32K out of core under `-Xmx1g` | M16 |
| GPU block encoding vs all-core CPU (M4 Max) | — | ≥ 5× throughput for 2K and larger sources, with identical bytes | M17 |
| GPU mip generation | — | ≥ 50% of the device's memory bandwidth | M17 |
| Quality guards | BC7 PSNR guards from M1 | Equal or better throughout | All |
| Determinism | Identical at any thread count | Identical at any thread count | All |

## Integration with the rest of Dynamis

| ID | Item | When | Notes |
|---|---|---|---|
| X1 | Texture cooking in DynamisAssetPipeline | After restructure Phase 12 merges | Reuse Phase 12's incremental cook stamp and manifest content digest, with `CookSettings.identity()`, `COOK_VERSION` and SCALE-3's provenance. The work happens in DynamisAssetPipeline, coordinated with the restructure session. |
| X2 | glTF image references | After restructure Phase 13 releases DynamisGltf 1.0.0 | DynamisGltf finds the images and DynamisTexture decodes them from a `ByteBuffer`. Each glTF slot maps to a MAT-5 preset. |
| X3 | GPU acceleration | M17 as a parallel track: GPU-1 after M1, GPU-2 after M2, GPU-3 after M9, all after DynamisGPU 2.0.0 | Built in DynamisGPU's `dynamis-gpu-texture` connector, using its compute API and never copying it (O5, TD7). Coordinate the module and its CI lanes with DynamisGPU's roadmap. |
| X4 | BOM | When 0.1.0 is published | Tell the owner, so restructure Phase 16 adds DynamisTexture to `dynamis-bom` and its layering check (Layer 2). |
| X5 | Environment maps for DynamisSky | M12 | Agree on the prefiltered cubemap layout and the spherical-harmonic coefficient order with DynamisSky before ENV-4 merges (TD5). |

## Out of scope

- **Waits for the renderer rewrite:**
  - GPU upload, residency and streaming (DynamisGPU and MeshForge's streaming milestone);
  - virtual-texture tiles (SCALE-1 prepares tiled processing, but the page format waits);
  - each material slot's final format (we ship defaults and presets);
  - runtime transcoding, such as Basis Universal and UASTC.
- GPU paths outside DynamisGPU (O5).
- Shading, material models and runtime image-based lighting, which belong to the renderer.
- Asset orchestration and cook scheduling, which belong to DynamisAssetPipeline.
- Texture authoring and painting, which are DCC tools' job.

## Verification references

| Piece | Reference | Milestone |
|---|---|---|
| PNG decoding | PngSuite, with ImageIO as a cross-check | M1 |
| Colour space resolution | PNG Third Edition chunk rules and ITU-T H.273 | M1 |
| Mipmaps | Analytic properties: mean, sRGB midpoint, coverage, unit normals and frequency response | M1 |
| KTX2 | KTX-Software 4.4.2 `ktx validate --warnings-as-errors`, and interoperation with KTX-Software | M1, M10, M12 |
| BC7 | bc7enc_rdo: bit-exact decoding, plus PSNR, SSIM and speed | M1 |
| BC1–BC5 | bc7enc_rdo and Compressonator, decoding within the D3D11 tolerance | M2 |
| Radiance HDR | The `colr_color` formula and hand-built encodings | M3 |
| BC6H | Compressonator | M3 |
| JPEG | libjpeg-turbo `djpeg` (bit-exact), with ImageIO as a cross-check | M5 |
| TGA, PSD | ImageMagick | M5, M14 |
| OpenEXR | The OpenEXR sample images and OpenEXR's tools | M6 |
| ASTC | astcenc | M7, M8 |
| ETC2 and EAC | etc2comp and etcpak | M7 |
| MS-SSIM and FLIP | libvmaf and NVIDIA's FLIP tool | M9 |
| RDO and Zstandard | bc7enc_rdo `-z`, and the `zstd` CLI | M10 |
| Specular anti-aliasing | A supersampled ground truth, integrated numerically in Java | M11 |
| Environment prefiltering | Brute-force Monte Carlo in Java, and Filament's `cmgen` | M12 |
| TIFF | ImageIO's TIFF plugin, with libtiff's tools | M14 |
| ICC transforms | LittleCMS `transicc` | M15 |
| GPU kernels | Byte-identical to DynamisTexture's CPU path on native Metal, MoltenVK and lavapipe | M17 |

Record every fixture's source, license and SHA-256. A fixture whose license forbids committing it is
supplied at test time and reported as a skipped test when absent.

## Open decisions

| ID | Question | Needed by | Recommendation |
|---|---|---|---|
| Q2 | Should a Vector API path be required for M4's targets, or only allowed? | M4 work order | Allowed. A kernel merges only with a measured JMH gain of at least 1.5× (PERF-2). |
| Q3 | Should JPEG decoding apply EXIF orientation? | M5 work order | No. Report the orientation in the metadata. Textures are authored upright, and rotating them silently would break UV layouts. |

Q1, on a reference decoder for EXR, is settled by O3: OpenEXR's own tools verify as a black box
(EXR-3).

## Status

| Milestone | Work order | Release | State |
|---|---|---|---|
| M1. PNG to BC7 KTX2 | [M1](dynamistexture-m1-work-order.md) | 0.1.0 | **Done.** [0.1.0](https://github.com/ljramones/DynamisTexture/releases/tag/v0.1.0) released 2026-12-06 from `fe268b8`; closeout merged at `202feef` ([chunk 4 review](dynamistexture-m1-chunk4-review.md)). |
| M2. Every LDR slot | [M2](dynamistexture-m2-work-order.md) | 0.2.0 | Work order issued 2026-12-06 |
| M3. HDR | [M3](dynamistexture-m3-work-order.md) | 0.3.0 | Work order issued 2026-12-07 |
| M9. Perceptual quality | | 0.4.0 | Not started |
| M4. Speed | | 0.5.0 | Not started |
| M10. RDO and supercompression | | 0.6.0 | Not started |
| M11. Material cooking | | 0.7.0 | Not started |
| M12. Environment maps and shapes | | 1.0.0, once M17 is complete | Not started |
| M17. GPU acceleration (parallel, in DynamisGPU) | DynamisGPU's | DynamisGPU releases | Work order issued 2026-12-07 ([work order](dynamisgpu-texture-work-order.md)); runs in a DynamisGPU Codex session. |
| M5, M6, M13, M14, M15, M7, M8, M16 | | 1.x | Not started |
