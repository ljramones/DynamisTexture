# DynamisGPU texture connector: chunk 2 review (GT4–GT11)

Status: Reviewed 2026-12-07 at DynamisGPU `main` `2c05f4b`.

**Verdict:**
- **Chunk 2 is accepted, and so the work order is complete.**
  - **GPU-1:** BC7 decoding.
  - **GPU-2:** Q24 mip generation and quantization.

  Both are byte-identical to DynamisTexture on native Metal, MoltenVK and lavapipe.
- **Speed:** GT10 was report-only. BOX meets the 50% target on implemented-pass traffic, and KAISER doesn't. Both carry over as speed follow-ups (S1).
- **One fix in DynamisTexture:** the specification doesn't describe the CPU's clamp of out-of-range Q24 inputs (CR33).

[Work order](dynamisgpu-texture-work-order.md) · [Chunk 1 review](dynamisgpu-texture-chunk1-review.md) ·
[Connector guide](https://github.com/ljramones/DynamicGPU/blob/2c05f4b/docs/texture.md) ·
[Corpus evidence](https://github.com/ljramones/DynamicGPU/blob/2c05f4b/docs/benchmarks/texture-mips-2026-12-07.md) ·
[Speed](https://github.com/ljramones/DynamicGPU/blob/2c05f4b/docs/benchmarks/texture-speed-2026-12-07.md)

## What was verified

| Claim | Evidence |
|---|---|
| PRs merged | #28 as `dbbcbd6`, #29 as `e96d611`, #30 as `b0b9d3f` and #31 as `2c05f4b`, each `MERGED`. No other session merged between them. |
| CI passed | Eight runs, one PR run and one `main` run per PR. All eight `success`, with 5 of 5 jobs each:<ul><li>47864724767 and 47866365048;</li><li>47866578255 and 47869349418;</li><li>47869800061 and 47871671783;</li><li>47871893758 and 47873436225.</li></ul> |
| Tests ran on every lane | In the final `main` run, on native Metal, MoltenVK, and lavapipe in both modes:<ul><li>`MipCapabilityTest`: 1 run, 0 skipped;</li><li>the BC7 suite: 4 run, 0 skipped;</li><li>the mip suite: 10 run, 1 skipped (`corpus`, gated on `texture.corpus` as a local evidence run, per the work order).</li></ul> |
| Coordination | Outside the module, its script and its docs, the chunk changed only:<ul><li>the 0.2.1 pin (POM property and three CI step names);</li><li>one line each in `AGENTS.md` and `README.md`;</li><li>two lines in `docs/roadmap.md`.</li></ul>No restructure-owned module was touched. |
| 0.2.1 pin | PR #29 is isolated, installs the bundle by digest `68032d88…a0ce737082`, and reports identical conformance summaries before and after the pin. |
| GT4–GT8 | The suite runs every seeded case in CI:<ul><li>conversion across 36 source combinations;</li><li>filtering across 84 cases;</li><li>20 normal and coverage cases, plus integer square roots at perfect-square boundaries;</li><li>eight packed outputs into guarded buffers;</li><li>the refusals for signed, HDR and no-INT64 inputs.</li></ul> |
| GT9, corpus | The evidence file records, per driver (Metal, MoltenVK and lavapipe), 12 digest-checked images, 24 chains and 288 levels: 2,592 comparisons and 5,100,273,360 bytes, with 0 mismatches. The reproduction command and manifest are in the file. |
| GT10, speed | In the same locked run, a 1 GiB streaming read measured 460.931 GB/s, with the 1.14.1 figures cited beside it. The report gives medians of 5 rounds for upload, GPU compute, readback and all-core CPU time. Both traffic models and their byte counts are written out. |
| GT11, docs | `docs/texture.md` covers layouts, ownership, the API, contracts, refusals and lane results. The module tables and roadmap link to it. |

## Speed, as measured

| Image | GPU compute | Upload + compute + readback | DynamisTexture, 16 cores | Compute only |
|---|---:|---:|---:|---:|
| 4096², BOX | 5.8 ms | 22.0 ms | 172 ms | 30× faster |
| 8192², KAISER | 38.5 ms | 103.4 ms | 1,053 ms | 27× faster |

- **Readback dominates end to end,** because the timed path returns every Q24 level at 16 bytes per texel. A cook that reads back quantized `RGBA8` moves a quarter of that.
- **On bandwidth:**
  - BOX reaches 56% of streaming bandwidth counting the bytes the implemented passes must move, and 16% counting only the source and returned levels.
  - KAISER reaches 34–36% and 10%. Its vertical pass is the largest cost: twelve taps of signed 64-bit multiply-add per axis.

## Items

### CR33. Say in `docs/mip-arithmetic.md` that Q24 inputs are clamped (DynamisTexture)

- **Where:** `docs/mip-arithmetic.md`, line 16, "Q24 inputs retain their codes."
- **Evidence:**
  - `IntegerPixels.expand` (`IntegerPixels.java:47`) applies `Math.clamp(word, 0, UNIT)` to `RGBA32_Q24` input.
  - The smallest witness is a 1×1 linear Q24 image (−1, 0, 0, 0): 0.2.0, 0.2.1 and all three GPU drivers return (0, 0, 0, 0).
  - GPU-2 pins this behaviour in `negativeQ24SourceMatchesReleasedClamp`.
- **Fix.** Replace the sentence with: "Q24 inputs are clamped to [0, Q]; codes in range are kept."
- **Bytes:** no output changes, so `COOK_VERSION` and rule 15 are unaffected.
- **Acceptance:** a docs-only PR with green CI.

### S1. GPU mip speed (later, with M4's speed work, in the DynamisGPU session)

Not scheduled. The measurements point to two changes:
- Fuse the two passes through on-chip tiles, so the 32-byte horizontal intermediate never reaches memory.
- Specialize base conversion for `RGBA8`; the trial halved that stage with identical bytes.

KAISER's 64-bit multiply cost is the remaining limiter. Any change must stay byte-identical.

## What is next for the GPU session

The work order is complete. The natural next GPU item is HDR mips: after the M3 chunk 1 review accepts `docs/hdr-arithmetic.md`, a short follow-on work order implements it the same way. GPU-3, block encoding, still waits for M9.
