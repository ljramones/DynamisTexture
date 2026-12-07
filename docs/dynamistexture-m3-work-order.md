# Work order: DynamisTexture M3, HDR

Status: Issued 2026-12-07.

| | |
|---|---|
| Implementer | Codex |
| Reviewer | Claude, against this document, at each chunk stop. Claude also publishes the release (`CLAUDE.md`). |
| Inputs | <ul><li>[Charter](charter.md)</li><li>[Roadmap](dynamistexture-roadmap.md): M3 items HDR-1–HDR-4; decisions O1–O5 and TD1–TD8</li><li>`CLAUDE.md`</li><li>The [M1](dynamistexture-m1-work-order.md) and [M2](dynamistexture-m2-work-order.md) work orders, whose rules carry over</li></ul> |
| Starting point | `main` at `732185f`, with 0.2.1 released. This file and the reviewer's roadmap edit are uncommitted. Phase 1 commits them and links this file from `docs/README.md`. |
| Repository | `github.com/ljramones/DynamisTexture` |
| Ends when | <ul><li>Radiance `.hdr` files decode exactly.</li><li>HDR images run through a float mip pipeline that a GPU could repeat.</li><li>They cook to BC6H (unsigned and signed), `RGBA16_SFLOAT`, `RGBA32_SFLOAT`, `B10G11R11_UFLOAT` and `E5B9G9R9_UFLOAT`, each with exact rounding.</li><li>BC6H decoding is bit-exact, and BC6H encoding meets G7 against Compressonator.</li><li>Release 0.3.0 is published.</li></ul> |

## Rules

Rules 1–11 of the M1 work order and rules 5 and 12–14 of the M2 work order apply, with these changes:

- **Rule 5 (black-box tools):** the M2 list. Compressonator V4.6.0, in its pinned Linux Docker fallback, is the BC6H reference. Anything else non-Java still stops the phase.
- **Rule 14 (bytes that don't change):** BC1–BC5 and BC7 block bytes don't change. `Bc7EncoderTest`, the BC1–BC5 regression hashes and the scalar encoder hashes stay as they are. Cook goldens change only through the writer string when `COOK_VERSION` moves.
- **Rule 15 (GPU-2's contract is frozen):**
  - `MipGenerator.generate`, `MipPlan`, `Quantize` and `docs/mip-arithmetic.md` keep their behaviour for every input, because the DynamisGPU texture session is implementing them byte for byte.
  - HDR uses a separate entry point.
  - If GPU-2 reports a specification defect, the reviewer handles it as a separate item.
- **Rule 16 (no stops on quality targets):**
  - If G7 isn't met after B3's full search, land the best variant, report the numbers and continue to the draft. The reviewer decides.
  - The only stops are the chunk ends, and the conditions in rule 5 and rule 15.
- **Rule 17 (the shared machine), added 2026-12-07:**
  - Take the benchmark lock for every timing run and every heavy job, meaning more than about 4 cores for more than about a minute. Heavy jobs include Docker reference encodes and comparisons, corpus-wide encodes and sweeps. Normal builds and unit tests don't need it.
  - Run each heavy step in the foreground through `DynamisGPU/scripts/with-benchmark-lock.py -- <command>`. For Docker, use `docker run --rm` in the foreground (never `-d`), or one `docker exec` per step into an existing container. Don't hold the lock across idle time, and don't start background work that outlives the step.
  - Before timing, run `uptime`. If the load average is above about 4, wait.
  - After 30 minutes of waiting, report `lsof /tmp/dynamis-gpu-benchmark.lock` to the owner. Never delete or replace the lock file.

## Chunks and stops

| Chunk | Phases | Stop point |
|---|---|---|
| 1 | 1, 2 | Phase 2 merged. The reviewer checks `docs/hdr-arithmetic.md`, the new formats' rounding and their KTX2 descriptors. |
| 2 | 3, 4, 5 | Draft release 0.3.0 ready. The reviewer publishes it; then Codex records the public download. |

Report once per chunk, listing every PR merged in it.

## Decisions (use these defaults)

| Topic | Default |
|---|---|
| Coordinates | Version `0.3.0-SNAPSHOT` from Phase 1 until Phase 5 sets `0.3.0`. |
| Which pipeline | The resolved output format decides. **HDR formats** (`BC6H_UFLOAT`, `BC6H_SFLOAT`, `RGBA16_SFLOAT`, `RGBA32_SFLOAT`, `B10G11R11_UFLOAT`, `E5B9G9R9_UFLOAT`) use the float pipeline. **Every other format** uses M2's Q24 pipeline, unchanged, which clamps float sources to [0, 1] as 0.2.x does. An LDR source cooked to an HDR format enters the float pipeline through `Images.toWorking`, which applies the exact sRGB decode. |
| New pixel format | `RGBA16_SFLOAT`: four IEEE binary16 channels, little-endian. It is the BC6H encoder's input and decoder output. `isFloat()` is true. |
| Radiance decoding | <ul><li>**Formula:** `colr_color` with the +0.5 offset: v = (m + 0.5) × 2^(e − 136) for e > 0, and 0 for e = 0. Every RGBE triple maps exactly to binary32, with no rounding.</li><li>**Output:** `RGBA32_SFLOAT`, alpha 1, colour space `LINEAR`, rows in standard order (top row first, left to right), whatever the orientation string.</li><li>**Format line:** `FORMAT=32-bit_rle_rgbe`, or a missing FORMAT line, is RGBE. `32-bit_rle_xyze` fails as `UNSUPPORTED`.</li><li>**Header values:** `EXPOSURE`, `COLORCORR` and `PRIMARIES` are recorded in `ImageMetadata` but not applied. Colour management is M15.</li><li>**Errors:** a truncated or malformed file fails as `MALFORMED`. `DecodeLimits` apply.</li></ul> |
| Non-finite input | A float source with NaN or ±infinity in any channel fails with `IllegalArgumentException` naming x, y and the channel. Negative values are kept. |
| HDR mip arithmetic | Specified in `docs/hdr-arithmetic.md`, which Phase 2 writes:<ul><li>**Storage:** levels are `RGBA32_SFLOAT`.</li><li>**Weights:** the taps and weights come from `MipPlan`'s integer rows, scaled by 2⁻²⁴, which is exact in binary32.</li><li>**Arithmetic:** each pass computes Σ wᵢvᵢ in binary32, adding products in unfolded tap order, horizontal pass first. No fused multiply-add, division, square root or transcendental function per texel. Java float arithmetic is IEEE and never contracts, so it is the reference.</li><li>**Not done:** no clamping, no alpha weighting and no coverage preservation. Alpha is filtered like any other channel.</li><li>**Usages:** NORMAL and COLOR_CUTOUT with an HDR output format are rejected.</li><li>**Why:** multiply and add only means a GPU that honours binary32 without contraction can repeat the bytes later (M17).</li></ul> |
| Float quantization | Round to nearest, ties to even, with saturation and no infinities. See the formats below. |
| HDR output formats | <ul><li>**`RGBA16_SFLOAT`:** binary16 with ties to even. Magnitudes beyond 65504 saturate to ±65504.</li><li>**`RGBA32_SFLOAT`:** stored unchanged.</li><li>**`B10G11R11_UFLOAT`:** unsigned 11-bit (R, G) and 10-bit (B) floats with 5-bit exponents and ties to even. Negatives and −0 become 0; values above the format maximum (65024 and 64512) saturate.</li><li>**`E5B9G9R9_UFLOAT`:** the EXT_texture_shared_exponent algorithm exactly, including its exponent-adjustment step, clamped to 65408. Negatives become 0.</li><li>All four ignore alpha except `RGBA16_SFLOAT` and `RGBA32_SFLOAT`.</li></ul> |
| BC6H block API | `BlockFormat` gains `BC6H_UFLOAT` and `BC6H_SFLOAT`. The encoder input is `RGBA16_SFLOAT`, linear; alpha is ignored. `BlockDecoder.decode` returns `RGBA16_SFLOAT`, with alpha 1.0 (`0x3C00`). `VkFormat` gains `BC6H_UFLOAT_BLOCK` (143) and `BC6H_SFLOAT_BLOCK` (144). |
| BC6H input range | **Unsigned:** negatives and −0 become 0 before encoding, and values above 65504 saturate to `0x7BFF`. **Signed:** magnitudes saturate to 65504. Count the clamped texels in the report. |
| BC6H decoder | <ul><li>**Model:** the Direct3D 11 functional specification and the Khronos Data Format Specification's BPTC float section: unquantize, interpolate with the 64ths weights, then finish unquantize.</li><li>**Edge cases:** sign extension and wrapping of transformed endpoints. Reserved mode values decode to 0 in every channel, as Direct3D specifies.</li><li>**Documentation:** quote both specifications in `docs/bc-formats.md`. Where they differ from each other, or from Compressonator's decoder, record the case and follow Direct3D.</li></ul> |
| BC6H error metric | Squared difference between source and decoded binary16 values, taken as ordered integers: the 15-bit magnitude for unsigned, and sign-magnitude mapped to a monotone signed integer for signed. This is the domain the hardware interpolates in, and it is close to logarithmic. M9 revisits the metric. |
| BC6H quality levels | **BEST:**<ul><li>all 14 modes, and all 32 partitions for the two-region modes;</li><li>endpoint fitting by principal axis and least squares, then endpoint quantization per mode with transformed-endpoint (delta) range checks and fallback;</li><li>a neighbourhood search on the quantized endpoints, repeated until nothing improves;</li><li>exact tie rules for determinism.</li></ul>**BALANCED and FAST:** search fewer modes and partitions. Document each level in `docs/bc-encoders.md`. |
| HDR metrics | Defined in `docs/hdr-metrics.md` and implemented in `texture-compare`.<ul><li>**mPSNR:** exposures c = −10, −9, …, +10; T(v) = round(clamp(255 × (2ᶜ v)^(1/2.2), 0, 255)) per RGB channel; MSE averaged over exposures, texels and channels; mPSNR = 10 log₁₀(255² / MSE).</li><li>**log-RMSE:** sqrt(mean over texels and RGB channels of (log₂ max(x, 2⁻¹⁴) − log₂ max(y, 2⁻¹⁴))²).</li><li>**Reference:** both encoders are scored against the same `RGBA16_SFLOAT` source level.</li></ul> |
| Cook settings | `Format` gains `BC6H_UFLOAT`, `BC6H_SFLOAT`, `RGBA16_SFLOAT`, `RGBA32_SFLOAT`, `B10G11R11_UFLOAT` and `E5B9G9R9_UFLOAT`. |
| `AUTO` | **Float sources:** COLOR goes to `BC6H_UFLOAT`, and DATA goes to `RGBA16_SFLOAT`. NORMAL and COLOR_CUTOUT keep their M2 choices through the Q24 pipeline (M6 revisits float normal maps). **Every other source:** M2's choices, unchanged. |
| `COOK_VERSION` | 4, from Phase 4. AUTO changes for float sources, and the writer string changes every golden. |
| KTX2 | Every new format's descriptor matches KTX-Software 4.4.2's `ktx create --raw` byte for byte, and passes `ktx validate --warnings-as-errors`. Transfer is linear. |
| HDR corpus | Six CC0 Poly Haven HDRIs at 2K (2048×1024 `.hdr`), added to `tools/corpus/corpus.tsv` with category `hdr`, URL, license and SHA-256. Choose them to span:<ul><li>direct sun with a peak above 10⁴;</li><li>overcast sky;</li><li>an interior with bright windows;</li><li>night with point lights;</li><li>a studio;</li><li>a sunset.</li></ul>Record each image's peak, median and 1st-percentile luminance. Downloads are manual, as before. |
| Fixtures | As in M2: each new fixture is at most 200 KB, and M3 adds at most 2 MB in all. Hand-built `.hdr` files cover every scanline type and orientation. Add one ≤ 200 KB crop of a corpus HDRI. |

---

## Phase 1. Radiance decoding, formats and references

**H1. Radiance HDR decoder** (HDR-1)
- Dispatch on `#?RADIANCE` or `#?RGBE` in `ImageDecoders`.
- Parse the header and the resolution line, and handle all eight orientation strings.
- Decode flat, old-RLE (repeat runs with the shifting count) and new-RLE scanlines. Mixed scanline types are allowed within one file.
- New RLE applies to widths from 8 to 32767; otherwise the scanline is flat or old-RLE.

**H2. Pixel format and validation.**
- Add `RGBA16_SFLOAT`, and the non-finite check from the Decisions.
- Rule 15 holds: `MipGenerator.generate` and `Images` keep their current results for every existing format.

**T1. References and corpus.**
- Pin Compressonator's BC6H options from its usage text: unsigned and signed, its highest quality, and its decode-to-float option. Record them in `tools/texture-compare/README.md`.
- Add the HDR corpus rows, and have the checksum verifier cover them.
- Add a writer for uncompressed float DDS (DX10, `R16G16B16A16_FLOAT`) in `texture-compare`, to feed Compressonator.

**Acceptance (Phase 1):**
- **Hand-built `.hdr` files:**
  - each scanline type and orientation;
  - widths 1, 7, 8 and 32767;
  - an exponent of 0;
  - m = 255 at e = 255;
  - truncated and malformed variants.

  Each decodes to the exact `colr_color` value or fails with the stated reason.
- **Round trip:** a test-only RGBE writer re-encodes the decoded corpus crop, and it decodes to identical floats.
- **Every corpus HDRI** decodes, with its luminance statistics recorded.
- **Fuzzing:** 10,000 seeded mutations of the fixtures either decode or fail with `TextureFormatException`, never another exception.
- **Unchanged:** existing tests pass; the BC and cook hashes are unchanged (rule 14).

## Phase 2. The float pipeline and float formats

**F1. Specification.** Write `docs/hdr-arithmetic.md`. Cover:
- the base conversion (identity for float sources, `Images.toWorking` for LDR);
- weights and tap order;
- the two passes;
- the absence of clamping;
- each format's quantization;
- a range note:
  - Each certified row has absolute weight mass at most 3/2, so two passes grow magnitudes by at most 9/4.
  - Inputs whose magnitude exceeds `Float.MAX_VALUE` × 4/9 fail like non-finite inputs.
  - A Radiance file can reach this: its largest value is about 1.7 × 10³⁸.

**F2. Float mips.** Add `HdrMipGenerator.generate(Image, MipSettings, SegmentAllocator)`, which returns `RGBA32_SFLOAT` levels.
- It reuses `MipPlan` for taps and weights.
- It is identical at 1, 2 and 8 workers.

**F3. Float quantization.** Add `HdrQuantize` for the four HDR formats, following the Decisions.

**F4. KTX2.**
- Add `VkFormat` entries and descriptors for `R16G16B16A16_SFLOAT` (97), `R32G32B32A32_SFLOAT` (109), `B10G11R11_UFLOAT_PACK32` (122), `E5B9G9R9_UFLOAT_PACK32` (123), `BC6H_UFLOAT_BLOCK` (143) and `BC6H_SFLOAT_BLOCK` (144).
- Compare each with `ktx create --raw`, in the manner of the M2 Phase 1 descriptor tests.

**Acceptance (Phase 2):**
- **Rounding is exact against an independent `BigDecimal` reference:**
  - every binary16 value as input;
  - every binary32 within ±2 ulps of every rounding boundary and saturation point;
  - 10⁷ seeded random binary32 values, for all four formats;
  - binary16 also matches `Float.floatToFloat16`, apart from the saturation rule.
- **Mips:**
  - a constant image stays exactly constant under 2:1 BOX reductions, where every weight is 1/2;
  - a box-filtered level equals a `BigDecimal` evaluation of the same sum, rounded at each step as specified;
  - negative lobes survive Kaiser without clamping;
  - non-finite inputs fail as specified;
  - the output is identical at 1, 2 and 8 workers.
- **KTX2:** every new descriptor matches `ktx create`, and `ktx validate` passes on the corpus crop cooked to each float format.
- **Unchanged:** rule 14's hashes, and GPU-2's contract (rule 15).

## Phase 3. BC6H

**B1. Decoder.** Implement it as the Decisions say, through `BlockDecoder`.

**B2. Decoder conformance:**
- Hand-built blocks for every mode, covering partitions, transformed endpoints with wrap and sign extension, and reserved modes.
- Compressonator's decoder on its own encodes of the corpus, and on our encodes, compared in binary16 bits.
- 100,000 seeded random blocks, unsigned and signed: our output against our checked-in expectations, and against Compressonator for every block. Where they differ, the Direct3D reading wins. List each such case with its mode in `docs/bc-formats.md`.

**B3. Encoder.** Implement it as the Decisions say, with FAST, BALANCED and BEST, deterministic at any worker count.

**G7. Quality gate.** On the six HDR corpus images, unsigned, Java BEST against Compressonator at its highest quality:
- **mPSNR:** the gap (Compressonator minus Java) must be at most 0.1 dB on average and 0.3 dB at most;
- **log-RMSE:** Java's mean must be at most Compressonator's, and no image above 1.05× Compressonator's.
- **Signed:** on the same images, with each image's linear values shifted by its median so that about half the values are negative. This is reported, not gated, because the corpus has no signed source.
- Rule 16 applies.

**G8. Decoder gate.** Zero unexplained differences in B2. Every difference from Compressonator is classified against the specification.

**Acceptance (Phase 3):**
- G7 and G8.
- Partial edge blocks (1×1, 5×3, 13×7).
- Determinism at 1, 2 and 8 workers.
- Rule 14's hashes.

## Phase 4. Cooking, goldens and the milestone report

**C1. Cook settings.** The new formats and `AUTO` rules from the Decisions, plus the non-finite check. NORMAL and COLOR_CUTOUT reject HDR output formats.

**C2. Goldens.**
- `COOK_VERSION` = 4.
- Re-record the seven existing goldens. Their block payloads must be unchanged, so show that only the writer metadata differs.
- Add four HDR goldens from the corpus crop: `BC6H_UFLOAT` under AUTO, `RGBA16_SFLOAT`, `B10G11R11_UFLOAT` and `E5B9G9R9_UFLOAT`.
- Each golden decodes and checks per-level floors: mPSNR and log-RMSE for HDR, as before for LDR.
- Add version 4 to `docs/cook-versions.md`.

**C3. Docs.**
- `docs/material-slots.md`: HDR rows. Say that an HDR source's COLOR slot means linear radiance, and that negative values and anything above 65504 are clamped in BC6H UF16.
- `README.md`: an HDR example.
- Also update `docs/README.md`, `docs/releases/unreleased.md` and the fixture README.

**T2. Milestone report**, `docs/benchmarks/hdr-<date>.md` and a matching CSV:
- every BC6H level, both signs, one thread and all cores, under the lock;
- mPSNR, log-RMSE and clamped counts;
- Compressonator quality at every setting it exposes;
- float-format rounding statistics;
- HDR mip timings beside the LDR Q24 timings.

Compressonator runs in Docker, so it has no timing; the roadmap's BC6H speed target moves to M4. Medians throughout (rule 12).

**Acceptance (Phase 4):** C1–C3 pass, the T2 report is committed, and G7 and G8 hold on the final code.

## Phase 5. Release 0.3.0 (draft)

As M2's Phase 6, with these changes:
- Set the version to `0.3.0`, and write `docs/releases/0.3.0.md` with the HDR slot rows, the format table and G7's results.
- Build the bundle twice and check the builds are identical. Record the JDK (Temurin 25.0.4+7).
- Extend the consumer smoke test to decode the corpus crop `.hdr` and cook it to `BC6H_UFLOAT`, beside the leaf and normal. All three must pass `ktx validate`.
- Merge, tag `v0.3.0`, create the **draft** release and stop (rule 13).
- After the reviewer publishes, verify the public download and record it in a docs PR.

## Not in this work order

- OpenEXR (M6), and float normal maps from EXR.
- Colour management and primaries conversion (M15).
- PQ and HLG transfer (CM-3).
- Perceptual and HDR-FLIP metrics (M9).
- BC6H speed work and its timing against a reference (M4).
- Environment-map prefiltering and cubemaps (M12).
- GPU kernels for HDR (M17). `docs/hdr-arithmetic.md` keeps that path possible.
