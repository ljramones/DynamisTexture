# Work order: DynamisTexture M2, every LDR material slot

Status: Issued 2026-12-06. The same day, the owner added Phase 4: mip arithmetic that GPUs can reproduce
exactly, which M17's GPU-2 needs. Amended after the [chunk 1 review](dynamistexture-m2-chunk1-review.md)
(CR20 and CR21, the G4 timing reference and the idle wait).

| | |
|---|---|
| Implementer | Codex |
| Reviewer | Claude, against this document, at each chunk stop. Claude also publishes the release (`CLAUDE.md`). |
| Inputs | [Charter](charter.md), [roadmap](dynamistexture-roadmap.md) (M2 items BC-1–BC-5; decisions O1–O5 and TD1–TD8), `CLAUDE.md`, and the [M1 work order](dynamistexture-m1-work-order.md), whose rules carry over |
| Starting point | `main` at `202feef`, with 0.1.0 released. This file, `docs/dynamistexture-gpu-1-2-brief.md` and the reviewer's roadmap edits are uncommitted. Phase 1 commits them and links both new files from `docs/README.md`. |
| Repository | `github.com/ljramones/DynamisTexture` |
| Ends when | Every LDR material slot cooks to its block format: BC7 for colour, BC5 for normals and BC4 for single-channel data, with BC1, BC2 and BC3 as opt-ins. The BC1–BC5 decoders match the specification and two references. Encoder quality and speed are reported against bc7enc_rdo and Compressonator, with G1–G3 met. Mip generation uses integer arithmetic that a GPU can repeat exactly. Release 0.2.0 is published. |

## Rules

Rules 1–11 of the M1 work order apply as written, with these changes and additions.

- **Rule 5 (Java only): the black-box tools are:**
  - KTX-Software 4.4.2;
  - bc7enc_rdo at the M1 commit, `b9438627eef73a1157e84201b6fa6eb2ffd6d9f0`, now also for BC1, BC3, BC4
    and BC5;
  - AMD Compressonator's command-line tool, pinned in T1;
  - Docker, only for the Linux fallback that T1 describes;
  - DynamisGPU's lock wrapper.

  Anything else non-Java still stops the phase.
- **Rule 12. Medians for timing.** Report timing aggregates as medians across images. A mean may appear
  only beside its median (chunk 3 closeout review).
- **Rule 13. Releases.** Phase 6 stops at a draft release. The reviewer publishes it and checks the public
  download. Codex then records that evidence in a docs pull request.
- **Rule 14. BC7 bytes don't change.**
  - Every refactor in this work order keeps the BC7 encoder's output identical.
  - `Bc7EncoderTest`'s hashes stay as they are.
  - `CookGoldenTest`'s version 1 hashes stay until Phase 4 changes the mip arithmetic and sets
    `COOK_VERSION` to 2.

## Chunks and stops

| Chunk | Phases | Stop point |
|---|---|---|
| 1 | 1 | Phase 1 merged. The reviewer checks the block API, pixel formats, KTX2 descriptors and decoder model before the encoders build on them. |
| 2 | 2, 3 | Phase 3 merged, with gates G1–G3 measured. Stop sooner if any gate reaches its stop condition. |
| 3 | 4 | Phase 4 merged. The reviewer checks `docs/mip-arithmetic.md`, the contract DynamisGPU's GPU-2 implements, before the owner hands the GPU brief over. |
| 4 | 5, 6 | Draft release 0.2.0 ready. The reviewer publishes it; Codex then records the public download (rule 13). |

Report once per chunk, listing every PR merged in it.

## Decisions (use these defaults)

| Topic | Default |
|---|---|
| Coordinates | Version `0.2.0-SNAPSHOT` from Phase 1 until Phase 6 sets `0.2.0`. |
| Block API | One public API replaces `Bc7Encoder`, `Bc7Decoder` and `Bc7Settings`, with no deprecated aliases. In `org.dynamisengine.texture.bc`: `BlockFormat` (`BC1`, `BC2`, `BC3`, `BC4`, `BC5`, `BC7`); `BlockQuality` (`FAST`, `BALANCED`, `BEST`); `AlphaPolicy` (`PRESERVE`, `NONE`), now a top-level type; and `BlockSettings(BlockQuality quality, AlphaPolicy alphaPolicy, int parallelism)`, whose `defaults()` are `BALANCED`, `PRESERVE` and one worker per processor. `BlockEncoder.encode(Image, BlockFormat, BlockSettings)` returns the blocks. `BlockEncoder.vkFormat(BlockFormat, Image, AlphaPolicy)` returns the output format. `BlockDecoder.decode(VkFormat, MemorySegment blocks, int width, int height)` returns an `Image`, and `BlockDecoder.decodeBlock(VkFormat, MemorySegment)` decodes one block. The per-format encoders and decoders are package-private. |
| Encoder inputs | BC1, BC2, BC3 and BC7: `RGBA8_UNORM`, either `SRGB` or `LINEAR`. BC4: `R8_UNORM` or `R8_SNORM`. BC5: `RG8_UNORM` or `RG8_SNORM`. BC4 and BC5 inputs must be `LINEAR`, because neither format has an sRGB variant. Any other input throws `IllegalArgumentException` naming the format. The input's pixel format decides signedness; there is no separate flag. |
| Output formats | See the table under Phase 1, A3. BC1 under `NONE` writes the `BC1_RGB` formats, and under `PRESERVE` the `BC1_RGBA` formats. |
| New pixel formats | `RG8_UNORM` (two channels), `R8_SNORM` and `RG8_SNORM`, plus `PixelFormat.isSigned()`. SNORM bytes are two's complement, and −128 decodes as −1.0, the same as −127. `Images.toWorking` expands `RG8_UNORM` to (r, g, 0, 1). It rejects SNORM formats, which are only encoder inputs and decoder outputs in M2. `R8_UNORM` keeps its luminance meaning in `toWorking`. |
| SNORM quantization | From a working value v in [0, 1]: x = clamp(2v − 1, −1, 1), then s = sign(x) · floor(127·\|x\| + 0.5). This is symmetric, so n and −n quantize to opposite codes, and a flat normal from an 8-bit source (127 or 128) becomes exactly 0. |
| Block layouts | **BC1, 8 bytes:** `c0` and `c1` as little-endian 16-bit 5:6:5 values (red in the high bits), then 32 index bits, two per texel in row-major order from bit 0. **BC2, 16 bytes:** 64 alpha bits, four per texel in row-major order from bit 0, then a BC1 colour block. **BC3, 16 bytes:** a BC4-style alpha block, then a BC1 colour block. **BC4, 8 bytes:** endpoints `e0` and `e1` as bytes, then 48 index bits, three per texel in row-major order. **BC5, 16 bytes:** a BC4 block for red, then one for green. Check each against the specifications and quote them in `docs/bc-formats.md`. |
| Endpoint expansion (BC1–BC3) | Bit replication, as rgbcx does: 5 bits to 8 as `(v << 3) \| (v >> 2)`, and 6 bits to 8 as `(v << 2) \| (v >> 4)`. This is not always v · 255 / (2ⁿ − 1) rounded: the largest gaps are 0.68 for 5 bits and 0.71 for 6 bits. If the Direct3D specification defines the exact quotient, record the deviation in `docs/bc-formats.md`; the model keeps replication. |
| BC1 palette (the decoder model) | Exactly rgbcx's `cBC1IdealRound4` mode in the pinned source, which bc7enc_rdo selects with `-r`. Its help text says it matches AMD Compressonator. Entries 0 and 1 are the expanded endpoints. **Four-colour mode** applies when `c0 > c1` as unsigned 16-bit values: entry 2 is (2a + b + 1) / 3 and entry 3 is (a + 2b + 1) / 3, per channel, in integer arithmetic. **Three-colour mode** applies otherwise: entry 2 is (a + b) / 2, truncated, and entry 3 is black. Entry 3 has alpha 0 in `BC1_RGBA` and in DXGI `BC1`, and alpha 255 in `BC1_RGB`, as Vulkan defines. Quote the rgbcx source lines and the Direct3D formulas in `docs/bc-formats.md`. |
| BC2 and BC3 colour blocks | Always decoded in four-colour mode, as the Direct3D specification requires (quote it). The encoder writes either `c0 > c1`, or `c0 == c1` with every index 0. Older decoders that choose the mode from endpoint order then agree. Reordering costs nothing: swap the endpoints and remap the indices. |
| BC2 alpha | Encode a4 = floor(a · 15 / 255 + 0.5), and decode a4 · 17. |
| BC4 palette (also BC3 alpha and BC5) | Index 0 is `e0` and index 1 is `e1`. **Eight values** when `e0 > e1` (a signed comparison for SNORM): index k from 2 to 7 is ((8 − k)·e0 + (k − 1)·e1) / 7. **Six values** otherwise: index k from 2 to 5 is ((6 − k)·e0 + (k − 1)·e1) / 5; indices 6 and 7 are 0 and 255 for UNORM, and −127 and 127 for SNORM. These are exact fractions, as the Direct3D specification defines them. The encoder never writes −128. |
| Decoder output | BC1–BC3 colour: the model's integers. BC3 alpha, BC4 and BC5: the exact fraction rounded half away from zero. rgbcx truncates these values instead, so its BC4 output can differ from ours by one. BC1, BC2, BC3 and BC7 decode to `RGBA8_UNORM`. BC4 decodes to `R8_UNORM` or `R8_SNORM`, and BC5 to `RG8_UNORM` or `RG8_SNORM`. sRGB formats decode with colour space `SRGB`, and everything else with `LINEAR`. |
| Error metric | **BC1–BC3 colour:** sum of squared differences between the stored source values and the decoder model's 8-bit palette, with equal weights for R, G and B. In `BC1_RGBA`, transparent texels have colour weight 0. **BC3 alpha, BC4 and BC5:** squared differences against the exact fractions. Compute them in integers scaled by 35, which keeps every palette entry exact without floating point. GPUs commonly filter these formats above 8-bit precision, which is why they use exact fractions. **Everywhere:** texels outside the image have weight 0. M9 revisits the metric. |
| Alpha policy by format | **BC7:** as in M1. **BC1, `NONE`:** every input alpha must be 255. The encoder writes `BC1_RGB`, and may use three-colour entry 3 as opaque black. **BC1, `PRESERVE`:** every input alpha must be 0 or 255, or `IllegalArgumentException`. The encoder writes `BC1_RGBA`. Texels with alpha 0 use entry 3 of three-colour mode, and opaque blocks never do, so they decode to alpha 255. **BC2:** `PRESERVE` quantizes alpha to 4 bits (0 and 255 stay exact). `NONE` writes 15, which decodes to 255. **BC3:** `PRESERVE` keeps opaque blocks at 255 and binary-alpha blocks exact; the six-value mode makes both exact. `NONE` writes a constant-255 alpha block. **BC4 and BC5:** no alpha; the policy is ignored. |
| Quality levels | **BC4, BC5 and BC3 alpha at `BEST`:** the optimal encoding under the metric for every block. The search is exhaustive over endpoint pairs and both modes, pruned only by bounds that provably keep the optimum. **BC1–BC3 colour at `BEST`:** both modes; cluster fit over every ordering along the principal axis; least-squares endpoint refinement; and an endpoint-neighbourhood search (±1 on each 5:6:5 component, repeated until nothing improves). Solid blocks use precomputed optimal single-colour tables. `BALANCED` and `FAST` search less. Document each level in `docs/bc-encoders.md`. |
| Cook settings | `quality` (`BlockQuality`) replaces `bc7Quality`. `Format` becomes `AUTO` (the default), `BC1`, `BC2`, `BC3`, `BC4`, `BC4_SNORM`, `BC5`, `BC5_SNORM`, `BC7` or `RGBA8`. `identity()` spells the new names. Callers who mean "the slot's format" use `AUTO`. |
| `AUTO` | **`COLOR` and `COLOR_CUTOUT`:** BC7. **`NORMAL`:** `BC5` (UNORM), chosen by the owner on 2026-12-06 from Phase 2's evidence. **`DATA`:** BC4 when the decoded source has one channel, otherwise BC7. The result depends only on the settings and the decoded source, so it stays deterministic. |
| Explicit formats in the cooker | **BC4, BC4 SNORM, BC5 and BC5 SNORM** need `NORMAL` or `DATA`, and are rejected for colour usages. BC4 stores channel 0, and BC5 stores channels 0 and 1; for `NORMAL`, those are X and Y of the unit normal. **BC1:** under `COLOR_CUTOUT`, the cooker sets each texel's alpha to 0 or 255 at `alphaThreshold` before encoding, so coverage is exact by construction. Under `COLOR`, a source with alpha other than 0 and 255 is rejected, with a message naming BC3 and BC7. |
| Normal-map contract | **`BC5` (UNORM, the default):** stores (n + 1) / 2 for X and Y of the unit normal. The renderer computes x = 2v − 1 and y likewise, then reconstructs z = sqrt(max(0, 1 − x² − y²)). **`BC5_SNORM` (opt-in):** stores X and Y directly, and the renderer reconstructs z the same way. Both are documented in `docs/material-slots.md` (C4). **Why UNORM:** on the corpus's two normal maps it had lower mean angular error than SNORM, by 0.065° and 0.147°, because SNORM re-rounds the 8-bit source onto 255 levels ([evidence](benchmarks/bc45-g2-2026-12-06.md)). |
| `COOK_VERSION` | 2, from Phase 4. Phase 5 changes cooked bytes again and re-records version 2's goldens without another bump, because version 2 has not shipped. It stays 2 once 0.2.0 ships. `docs/cook-versions.md` records each version's golden digests; version 1 is 0.1.0's. |
| Mip arithmetic | Phase 4's specification replaces M1's "Filter arithmetic" decision and its transfer encodings for LDR images. `RGBA32_SFLOAT` stays reserved for HDR (M3). |
| Corpus | M1's twelve images, unchanged. TOOL-1 moves the manifest to `tools/corpus/corpus.tsv`. The inputs for each format are in T2. |
| References | **bc7enc_rdo:** BC1 with `-1` and BC3 with `-3`, always with `-r` so it targets our decoder model; levels `-L0` to `-L18`. BC4 with `-4` and BC5 with `-5`, at `-hl` and at search radii `-hr5`, `-hr10`, `-hr20` and `-hr40`; its highest setting is the radius with the lowest corpus error, with ties going to the faster. Always write DX10 DDS files (`-f`). bc7enc_rdo has no BC2 and no SNORM. **Compressonator:** BC1–BC5, including `BC4_S` and `BC5_S`, at every quality setting it exposes. Read the option names from each tool's usage text (T1). |
| Fixtures | As in M1. Each new fixture is at most 200 KB, and M2 adds at most 2 MB in all. |

---

## Phase 1. Block API, formats and decoders

**A1. Block API** (`org.dynamisengine.texture.bc`)
- Introduce the API in Decisions. Move BC7 behind it, then delete `Bc7Encoder`, `Bc7Decoder` and
  `Bc7Settings`.
- Move block iteration, partial-edge handling and worker splitting into one package-private driver that
  every encoder uses.
- Update the cooker, tools, tests, consumer smoke test, `README.md` and `docs/bc7-encoder.md`.
- **Acceptance:**
  - BC7 bytes are unchanged (rule 14).
  - `BlockEncoder.vkFormat` returns the format table's value for every combination, and rejects every
    invalid one. The test enumerates every combination.

**A2. Pixel formats.**
- Add `RG8_UNORM`, `R8_SNORM` and `RG8_SNORM`, as Decisions defines them.
- **Acceptance:** `Images.toWorking` round-trips `RG8_UNORM` and rejects SNORM. Every enum value has a
  test for its channel count, size, alpha and signedness.

**A3. KTX2 formats.**

| `BlockFormat` | Input or policy | `VkFormat` (value) |
|---|---|---|
| BC1 | `NONE`, `LINEAR` / `SRGB` | `BC1_RGB_UNORM_BLOCK` (131) / `BC1_RGB_SRGB_BLOCK` (132) |
| BC1 | `PRESERVE`, `LINEAR` / `SRGB` | `BC1_RGBA_UNORM_BLOCK` (133) / `BC1_RGBA_SRGB_BLOCK` (134) |
| BC2 | `LINEAR` / `SRGB` | `BC2_UNORM_BLOCK` (135) / `BC2_SRGB_BLOCK` (136) |
| BC3 | `LINEAR` / `SRGB` | `BC3_UNORM_BLOCK` (137) / `BC3_SRGB_BLOCK` (138) |
| BC4 | `R8_UNORM` / `R8_SNORM` | `BC4_UNORM_BLOCK` (139) / `BC4_SNORM_BLOCK` (140) |
| BC5 | `RG8_UNORM` / `RG8_SNORM` | `BC5_UNORM_BLOCK` (141) / `BC5_SNORM_BLOCK` (142) |
| BC7 | `LINEAR` / `SRGB` | as in M1 (145 / 146) |

- `VkFormat` gains these values and each format's block size (8 bytes for BC1 and BC4, otherwise 16).
- Level alignment is lcm(block bytes, 4).
- `KtxLayout.descriptor` writes the Khronos basic descriptor for each format:
  - colour models BC1A, BC2, BC3, BC4 and BC5;
  - their samples, channel IDs and bit ranges;
  - the sRGB transfer function, with the alpha sample marked `LINEAR`;
  - the SIGNED qualifier and sample bounds for SNORM.

  Take every field from the Khronos Data Format Specification's table for that format, and cite the
  section in a comment.
- `Ktx2Reader` reads every new format.
- **Acceptance:**
  - For every new `VkFormat`, a written file with a full mip chain and odd dimensions passes
    `ktx validate --warnings-as-errors`.
  - Each descriptor equals the bytes the specification's table gives. Where KTX-Software 4.4.2 can write
    a file in that format (for example with `ktx create` from raw data), the descriptors are
    byte-identical. Report which formats that covered.
  - `Ktx2Reader` reads back every file, and its mutation fuzz test includes the new formats.

**D1. BC1 decoder**, both variants. **D2. BC2 and BC3 decoders.** **D3. BC4 and BC5 decoders**, UNORM and
SNORM.
- Each follows the Decisions layouts and palettes.
- Each checks the level length and decode limits as M1's BC7 decoder does.
- Every bit pattern decodes; none throws.

**T1. Reference builds** (`tools/texture-compare/`, a Java program; T2 grows it)
- Reuse M1's bc7enc_rdo build at the pinned commit.
- **Compressonator:**
  - Pin the latest Compressonator release that has a command-line tool. Record its version and SHA-256.
  - Use its release binary for the host if there is one, or build the CLI from the pinned tag with CMake.
  - If neither runs natively on macOS arm64, run it in Docker on Linux for quality only, and report its
    timing as unavailable.
  - If it needs anything else, stop and report.
- Read both tools' option names from their usage text, and record them in the tool README.

**D4. Decoder fixtures and conformance**
- Run both references on M1's three committed crops and on a solid-colour grid, in every format and
  variant each supports.
- Commit their DDS outputs and decoded images, and record them in the fixture README.
- Extend the test DDS reader to DX10 headers for BC1–BC5, and to DX9 FourCC headers where a reference
  writes one.

**Acceptance (Phase 1):**
- **Specification:** for every format, mode, variant and sign, hand-built blocks decode to values
  derived from the specification, and the test comments show the derivation. The blocks cover:
  - BC1 in both modes and both variants;
  - BC2's nibble order;
  - BC4 in both modes and both signs, with an endpoint of −128;
  - BC3 and BC5 composition.
- **References:**
  - Our BC1 and BC3 colour decoding equals bc7enc_rdo's `-r` output at every texel.
  - Our BC4, BC5 and BC3 alpha are within ±1 of rgbcx's truncated output. Report the count at each
    difference.
  - Compressonator's decoded output is within ±1 everywhere. Report the count at each difference, and
    explain any larger difference before merging.
- **Hostile input:** 100,000 random blocks per format (seed 42) decode without exceptions, and wrong
  level lengths throw `TextureFormatException`.
- **Docs:** `docs/bc-formats.md` holds the layouts, palettes and decoder model, quoting the Direct3D 11
  functional specification and the Khronos Data Format Specification, with every deviation explained.

---

## Phase 2. Comparison tool, BC4 and BC5

**T2. `texture-compare`** (`tools/texture-compare/`, TOOL-2)
- Grow T1 into the comparison tool, with a mode for each of BC1, BC2, BC3, BC4 and BC5, and a `bc7` mode
  that ports `bc7-compare`. Move the shared code out of `bc7-compare`, then delete that directory.
  Keep Phase 1's bounded idle wait, which the owner requested, with its test (chunk 1 review).
  M1's commands keep working at the `v0.1.0` tag. Say so in the new tool's README and at the top of
  both M1 benchmark reports.
- Move the corpus manifest to `tools/corpus/corpus.tsv` (TOOL-1), with its hashes unchanged.
- **Inputs for each format** come from the twelve corpus images. The tool generates them deterministically
  and checks their hashes:

| Format | Inputs | Gate metric |
|---|---|---|
| BC1 | The 8 images without alpha (4 albedo, 2 normal, 2 data, with gray expanded to RGB), ours under `NONE`. The 2 cut-outs, ours under `PRESERVE`, are reported only. | RGB PSNR |
| BC2 and BC3 | The 4 images with alpha, ours under `PRESERVE` | RGBA PSNR, equal weights |
| BC4 | 10 single-channel inputs: the 2 data maps, the alpha of the 4 alpha images, and the green channel of the 4 albedo maps | Exact-fraction error |
| BC5 | 6 two-channel inputs: R and G of the 2 normal maps and of the 4 albedo maps | Exact-fraction error |
| BC4 and BC5 SNORM | The same inputs, mapped by the SNORM rule | Exact-fraction error |

- **Metrics**, besides each gate metric:
  - PSNR of the 8-bit decoded image;
  - SSIM, as in M1;
  - alpha behaviour and cut-out coverage, as in M1;
  - for the normal maps, angular error in degrees (mean, 99th percentile and maximum). Measure it after
    reconstructing Z, against the normalized floating-point level-0 normals.
- **Decoder robustness (BC1, report only):** decode every BC1 and BC3 output under rgbcx's NVIDIA and AMD
  models as well. Port those models into the tool, check that they match bc7enc_rdo's `-n` and `-m`
  output exactly, and report PSNR under each.
- **Timing:** M1's method, with native wall time, matched overhead and load sampling. Report medians
  (rule 12).
- **Determinism checker:** output digests at 1, 2 and 8 threads and at all cores.

**E1. BC4 encoder**, UNORM and SNORM.
- At `BEST`, the optimal encoding (Decisions). `BALANCED` and `FAST` are faster, and are documented.

**E2. BC5 encoder.** Two BC4 blocks, one per channel.

**Acceptance (Phase 2):**
- **Optimality oracle:** a test brute-forces all 65,536 endpoint pairs, which cover both modes, on at
  least 1,024 blocks, within 60 s.
  - The blocks are drawn from the crops, synthetic patterns, and random blocks (seed 42).
  - They include solids, two-value blocks and full-range blocks.
  - `BEST`'s error equals the optimum on every block, for both signs.
- The encoder never writes −128.
- Partial blocks (1×1, 3×5, 5×3 and 6×6) encode and decode, and texels outside the image change nothing.
- Determinism: `parallelism` 1 and 8 give identical bytes.
- Regression guards: PSNR floors and SHA-256 per crop, format and level, as in M1.
- **G2 (BC4 and BC5 quality).** On every UNORM input, `BEST`'s exact-fraction error is at most each
  reference's error at its highest setting.
  - SNORM, against Compressonator only, is reported. Compressonator maps unsigned input to SNORM by its
    own rule, so state that rule beside the numbers.
  - **Stop and report on any failure**, because it means `BEST` is not optimal.
- **Normal-map evidence for C1:** report the angular error of `BC5_SNORM` and `BC5` at `BEST`, and of
  M1's BC7 at `BEST`, on both normal maps. If `BC5` beats `BC5_SNORM` on mean angular error by more than
  0.01° on both maps, say so in the PR. The owner may then change the `AUTO` default.
  - **Outcome:** it did, by 0.065° and 0.147°. On 2026-12-06 the owner made `BC5` (UNORM) the
    `NORMAL` default.

---

## Phase 3. BC1, BC2 and BC3

**E3. BC1 encoder**, both variants and both modes.
- Implement the search in Decisions for each level, and document it in `docs/bc-encoders.md`.
- Under `NONE`, three-colour mode may use entry 3 as black.

**E4. BC2 and BC3 encoders.**
- Colour uses the BC1 search in four-colour mode only, following the endpoint-order rule.
- BC2 alpha follows its quantization. BC3 alpha uses the BC4 search, constrained by the alpha policy.

**Acceptance (Phase 3):**
- **Solid colours:** for all 256 grays and the 17-level grid, `BEST`'s error equals a brute-force
  optimum. The brute force searches every endpoint value in each channel and both modes, and respects
  each mode's endpoint-order condition.
- **Alpha:** each format's policy holds on the crops and on synthetic images, at every level.
- **BC3 alpha optimality:** on Phase 2's oracle blocks, used as alpha, `BEST` equals the brute-force
  optimum among the encodings that satisfy the alpha policy.
- **Endpoint order:** every BC2 and BC3 block produced on the corpus has `c0 > c1`, or `c0 == c1` with
  every index 0.
- **Partial blocks, determinism and regression guards**, as in Phase 2.
- **Histograms:** the PR reports, for each level, the share of four-colour, three-colour and
  three-colour-black blocks.
- **G1 (BC1 quality).** On the 8 images without alpha, compare `BEST`'s RGB PSNR with the better of
  bc7enc_rdo `-1 -r -L18` and Compressonator's highest BC1 quality, per image.
  - The mean gap is at most 0.1 dB, and no image trails by more than 0.3 dB.
  - **Stop and report** if the mean exceeds 0.3 dB or any image trails by more than 0.6 dB.
- **G3 (BC3 quality).** The same comparison and thresholds, using RGBA PSNR on the 4 images with alpha.
  Ours must also keep the `PRESERVE` guarantees.
- **BC2** is reported against Compressonator, without a gate.

---

## Phase 4. Reproducible mip arithmetic

**Why.**
- M17's GPU-2 must produce mip levels byte-identical to the CPU, on Metal, MoltenVK and lavapipe (TD7).
- Today `MipGenerator` calculates in `double`, which Apple GPUs don't support.
- DynamisGPU's documentation says device division and square roots are not correctly rounded, and its
  only kernels exact on every device use integers.
- So the LDR mip path moves to integer arithmetic that a kernel can repeat exactly. Owner decision,
  2026-12-06.

**MA1. Specification** (`docs/mip-arithmetic.md`, written first)
- This document is the contract that DynamisGPU implements. The reviewer checks it at the chunk 3 stop.
- **Per-texel work uses integers only:** add, subtract, multiply, shifts, comparisons, selects, and
  division by a positive integer with a stated rounding rule.
- **Floating point is allowed only in setup,** computed once on the CPU with `StrictMath`: filter
  weights, conversion tables and thresholds. Its results are integer tables, which a device receives as
  data.
- **Widths:** state each intermediate's range and integer width, with the proof. Stored values are 32-bit.
  Accumulators, products and divisions are 64-bit (CR26). The DynamisGPU session must confirm 64-bit
  integer support on its three lanes.
- **Defaults** (CR26 replaced the original 16-bit design; deviate only for a measured reason, and say so):
  - **Working values:** linear light as fixed point with 24 fractional bits (2²⁴ = 1.0), in signed 32-bit
    containers, alpha included.
    - Every level is stored this way: 16 bytes per texel, the same as M1's float levels.
    - Add a working pixel format for it.
  - **Input conversion:**
    - 8-bit sRGB through a 256-entry table, round(2²⁴ · EOTF(c / 255)); 16-bit sRGB through a
      65,536-entry table;
    - linear inputs scaled exactly and rounded, v · 2²⁴ / (2ⁿ − 1);
    - `RGBA32_SFLOAT` clamped and rounded.
  - **Weights:** M1's `BOX` and `KAISER` weights, computed as today, then quantized for each output
    texel to signed integers that sum to exactly 2²⁴. Round each weight to nearest, then give the
    remainder to the taps with the largest rounding remainders, with ties going to the lower index.
  - **Filtering:** horizontal, then vertical. Accumulate Σ wᵢ·vᵢ in 64 bits and round with a bias of 2²³
    and an arithmetic right shift by 24. Don't clamp between the passes; clamp to [0, 2²⁴] after the
    vertical pass, because `KAISER` rings.
  - **M1's semantics, in integers:**
    - **Alpha weighting:**
      - Premultiply each source texel, P = round(C × A / 2²⁴), keeping 24 fractional bits.
      - Filter P like any other channel.
      - After the vertical pass, the colour is round(P × 2²⁴ / A) in 64 bits, with M1's rule for a
        nonzero divisor, then clamped.
      - Use the unweighted colour where the filtered alpha is 0.
      - This one path replaces CR24's and CR25's special cases.
    - **Coverage:** a 24-step bisection over an integer scale, with integer counting.
    - **Normals:** signed fixed point, an integer square root and rounded division, with (0, 0, 1)
      below a stated length.
  - **Quantization:**
    - UNORM8 is floor((255 · v + 2²³) / 2²⁴);
    - sRGB8 uses a 255-entry threshold table at 24 bits, computed from M1's encoding formula: the code is
      the number of thresholds at or below v;
    - SNORM follows the SNORM rule, in integers.

**MA2. The plan** (`org.dynamisengine.texture.mip`)
- A public `MipPlan` holds everything a device needs:
  - level sizes;
  - each axis's tap indices and integer weights;
  - the conversion and threshold tables;
  - the coverage and normal parameters.
- `MipGenerator.plan(...)` builds it from the source's size, pixel format, colour space and
  `MipSettings`.
- The CPU path executes the plan, and a GPU uploads the same plan. Its Javadoc names it as M17's CPU
  reference contract.

**MA3. Implementation.**
- `MipGenerator` returns levels in the 24-bit working format. Update `Quantize`, the cooker, `MipChain`
  and every caller to match.
- Set `COOK_VERSION = 2`, and re-record the existing goldens.

**MA4. Quality against M1.**
- Keep 0.1.0's double-precision generator in test scope as an oracle, copied from `v0.1.0`.
- Run it on the committed crops, generated edge cases (odd sizes, 1×N and N×1) and the corpus, for every
  filter, edge mode and usage.
- **How to run it:** run the whole matrix (every crop, generated case, corpus image, filter, edge mode
  and usage) to the end. Collect every out-of-bound value with its diagnostics (CR27).
- **The gate is per level (CR28).** For each level, feed the oracle's previous level, rounded to the
  24-bit working format, through the candidate's arithmetic. Every resulting 8-bit code is within 1 of
  the oracle's, except values the two exceptions below cover at that level.
  - This tests what the specification defines: each step's arithmetic.
  - Exempt values carry legitimate differences into later levels, so end-to-end comparisons can't be
    held to ±1.
  - **Exceptions**, for the only two divisions by data:
    - colour from alpha weighting, where the filtered alpha, before coverage scaling, is below 1/510 or
      κ_α > 16;
    - normal components, where the filtered length is below 1/510 or κ_n > 16.

    κ = Σ |wᵢⱼ| xᵢⱼ / |Σ wᵢⱼ xᵢⱼ| over the texel's 2D footprint, with M1's real-valued weights.
- **Coverage is judged against its target (CR28).** At each level, coverage is within one texel of the
  target, or at least as close to it as 0.1.0's. Under coverage preservation, alpha answers to this
  rule instead of ±1.
- **End to end,** report each combination's share of changed codes, codes differing by more than 1,
  exempt counts and largest differences, with no bound.
- **Violations of the per-level gate are implementation defects:** fix them within the phase and keep
  going. The specification is settled.

**MA5. Device readiness.**
- **Checked widths:** a test mode checks every intermediate against its stated width, on the corpus and
  the edge cases. Nothing overflows.
- **No floating point per texel:** a test reads the per-texel classes with `java.lang.classfile` and fails
  on any `float` or `double` instruction.
- **Determinism:** `parallelism` 1, 2 and 8 give identical levels.

**MA6. Speed.** Report CPU mip-generation time before and after, as medians at one thread and at all
cores, under the lock.

**Acceptance (Phase 4):**
- MA4–MA6 pass, and `docs/mip-arithmetic.md` is merged.
- The goldens are re-recorded at version 2.
- The block encoders are unaffected; rule 14's BC7 hashes and the BC1–BC5 regression hashes are
  unchanged.

---

## Phase 5. Material slots and milestone report

**C1. Cook settings.** Apply the Decisions for cook settings, `AUTO` and explicit formats. Phase 2's
normal-map evidence confirms the `NORMAL` default, or the owner changes it.

**C2. Quantization.**
- `Quantize` gains R8, RG8 and both SNORM targets, following the SNORM rule.
- The cooker passes BC5 the X and Y of the renormalized normal, and BC4 channel 0.
- Before BC1, `COLOR_CUTOUT` sets each texel's alpha to 0 or 255 at the threshold.

**C3. Goldens.**
- `COOK_VERSION` stays 2, as Phase 4 set it.
- Re-record the five goldens under `AUTO`, which moves the normal to `BC5` and the roughness to
  BC4. Add two goldens: the leaf crop as a BC1 cut-out, and the 13×7 gradient, which has smooth
  alpha, as BC3.
- The end-to-end check decodes with `BlockDecoder` and scores each golden's own gate metric. For the
  normal golden it also checks angular-error floors.
- Record versions 1 and 2 in `docs/cook-versions.md`.

**C4. Material-slot contract** (`docs/material-slots.md`)
- For each usage and format: the channels stored, the format chosen, and what the renderer must do.
- That covers Z reconstruction for both BC5 forms, and taking opacity from the material (TD8).
- It also covers `BC1_RGB`'s black entry: a renderer that maps it to DXGI `BC1` sees alpha 0 there and
  must ignore alpha.

**T3. Milestone report.**
- Run every encoder at every level on the full corpus, at one thread and at all cores, under the lock.
- Write `docs/benchmarks/bc1-5-<date>.md` and a matching `.csv`.
- **G4 (time, report only):** for each format, `BEST`'s single-thread median per image is at most 10×
  the faster reference's highest setting.
  - Compressonator runs only in Docker (Phase 1), so its timings are unavailable. G4 compares against
    bc7enc_rdo.
  - BC2 and the SNORM formats have no timed reference; report their times without a ratio (chunk 1
    review).
- **G5 (curves):** quality and both timings for every level of every encoder, plus BC1 decoder
  robustness.

**C5. Docs.** Update `README.md` (the slot table and an example for each usage), `docs/README.md`,
`docs/releases/unreleased.md` and the fixture README.

**Acceptance:** C1–C3 pass, T3's report is committed, and G1–G3 hold on the final code.

## Phase 6. Release 0.2.0 (draft)

As M1's Phase 6, with these changes:
- Set the version to `0.2.0`. Write `docs/releases/0.2.0.md`, including the material-slot table and the
  normal-map contract.
- Build the bundle twice, check that both builds are identical, and record the JDK.
- Extend the consumer smoke test to cook a normal map to `BC5` as well as the leaf to BC7. Both
  must pass `ktx validate`.
- Merge, tag `v0.2.0`, create the **draft** release, and stop (rule 13).
- After the reviewer publishes, verify the public download and record it in a docs pull request. The
  owner then passes 0.2.0 to the restructure session for the BOM.

## Not in this work order

- BC6H and HDR (M3).
- Perceptual metrics (M9). They change the encoders' error metric.
- Speed (M4): TD2's shared pool, dynamic row claiming (chunk 3 closeout review) and the Vector API.
- Rate-distortion optimization and supercompression (M10).
- Channel packing and ORM maps (M11).
- GPU kernels (M17), which run in the DynamisGPU session. Phase 4 supplies GPU-2's CPU reference.

## Status (Codex updates this table in each phase's pull request)

| Phase | Items | PR | Merge commit | Notes |
|---|---|---|---|---|
| 1 | A1–A3, D1–D4, T1 | [#11](https://github.com/ljramones/DynamisTexture/pull/11) | `b1b68ee` | BC7 hashes preserved. All 12 new descriptors match KTX-Software 4.4.2. All 52 reference comparisons passed, with Compressonator V4.6.0 running in Linux Docker for quality. |
| 2 | T2, E1, E2, G2 | [#12](https://github.com/ljramones/DynamisTexture/pull/12) | `058fba1` | G2 passed all 16 UNORM inputs. BC5 UNORM had lower mean angular error on both normals. [Evidence](benchmarks/bc45-g2-2026-12-06.md) |
| 3 | E3, E4, G1, G3 | [#13](https://github.com/ljramones/DynamisTexture/pull/13) | `18a3bfc` | G1 and G3 passed on all 12 gated inputs. [Quality and histograms](benchmarks/bc123-2026-12-06.md) |
| 4 | MA1–MA6 | [#14](https://github.com/ljramones/DynamisTexture/pull/14) | `25a580b` | CR28 passed all 4,536 levels and 1,134 coverage checks. MA5 passed at 1, 2 and 8 workers. MA6 measured 12 images at 1 and 16 workers. [Quality, device checks and CPU timings](benchmarks/mip-cr28-2026-12-06.md) |
| 5 | C1–C5, T3, G4, G5 | [#15](https://github.com/ljramones/DynamisTexture/pull/15) | `ec13c45` | Seven version 2 cook goldens. G1–G3 pass. [G4/G5 milestone report and per-image measurements](benchmarks/bc1-5-2026-12-06.md) |
| 6 | Release 0.2.0 | [#18](https://github.com/ljramones/DynamisTexture/pull/18) | `ef2bb9a` | Two clean Temurin 25.0.4+7 builds matched, SHA-256 `dc6c98df745ee841e0eef1e06d124298f272b77d9ff090692376513defee3630`. The installed module cooked and validated the leaf (BC7 sRGB) and normal (BC5 UNORM). [Release notes](releases/0.2.0.md) · [Chunk 4 review](dynamistexture-m2-chunk4-review.md) |

The reviewer published [v0.2.0](https://github.com/ljramones/DynamisTexture/releases/tag/v0.2.0) as latest on 2026-12-07T15:28:42Z (release ID 472492925) on the original tag. The published notes include the BC1–BC3 hardware-decoder issue. For CR29, Codex downloaded both assets anonymously. HTTP 200 returned 4,605,032 bytes for the ZIP and 98 bytes for `SHA256SUMS`. `shasum -a 256 -c SHA256SUMS` passed with the ZIP digest above. The checksum file’s SHA-256 was `c274c0e4fee75d4e634b35e13d734326ce651fb62dc79ae8ca56fd96384d9c58`. Both digests match the reviewed release.
