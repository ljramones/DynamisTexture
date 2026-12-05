# M1 chunk 3 review (Phases 4 and 5)

Status: Reviewed 2026-12-05 at `main` `12c3750` and the Phase 5 draft head `4254b64`.

**Verdict:**
- **Phase 4 is accepted.**
- **The Phase 5 stop was correct and honestly reported, but the gate it failed was mis-specified.** That
  error is the reviewer's.
  - T-G1 compared RGB error only, against a reference that gets some of its RGB quality by not keeping
    alpha.
  - Measured like for like, Java `BEST` trails by 0.431 dB, not 0.970 dB. Fitting every partition
    brings that to 0.238 dB.
- **Phase 5 continues on PR #7** with items CR7–CR13. It merges when the revised T-G1 passes.

[Work order](dynamistexture-m1-work-order.md) · [Chunk 2 review](dynamistexture-m1-chunk2-review.md) ·
[Quality report under review](benchmarks/bc7-2026-12-05.md)

## What was verified

| Claim | Evidence |
|---|---|
| PR #6 merged as `12c3750`; PR #7 is a draft at `4254b64` | `gh pr view 6` and `gh pr view 7` |
| CI green on `63cffd5` (push and PR), `12c3750` on `main`, and `4254b64` (push and PR) | Runs 47565297360, 47565304453, 47565641798, 47574221910 and 47574248567, all `success` |
| 781 tests, none skipped; Checkstyle steady at 35 | Local `mvn -B -ntp clean verify` at `4254b64` with `DYNAMIS_TEXTURE_REQUIRE_KTX=true`. `Ktx2ValidationTest` ran 32 cases, and `CookGoldenTest` ran 7. |
| Java `BEST` figures | Reproduced exactly from a clean build: metal roughness 67.456 dB, with the same mode histogram |
| Reference figures | The reference logs print the same RGB PSNR. Fern's log prints RGBA 54.824 dB, which matches a recomputation from the CSV. |
| The Linux ISPC fallback was allowed | Work order T2, Timing: "take bc7e.ispc's quality figures from a Linux run" |
| PR #6 carried the chunk 2 review, the charter and the first roadmap extension; the Phase 3 **Merged** column now reads `a1c3981` | `git diff --stat a1c3981 12c3750` |
| The later roadmap edit (O5, TD7, M17) is uncommitted | `git status` on `m1/phase-5`. That is correct: Codex had no instruction to commit it. CR13 now gives one. |

## Why the gap measured 0.97 dB

### The reference does not keep alpha

The reference's decoded alpha images for the twelve-image corpus were histogrammed. bc7enc_rdo logs
"Source image is opaque." for every opaque input, and still does the following:

| Image | Opaque source texels decoded as alpha 254 |
|---|---:|
| rock | 319,846 (7.6%) |
| wood | 554,024 (13.2%) |
| fabric | 664,546 (15.8%) |
| metal | 1,526,962 (36.4%) |
| rock-normal | 195 |
| wood-normal | 53,965 (1.3%) |
| metal-rough | 3,006,432 (71.7%) |
| fabric-rough | 1,795,436 (42.8%) |

- **Why the reference writes 254.** On opaque blocks, bc7e.ispc treats alpha as free. Mode 6 can then
  spend its p-bits on RGB precision, decoding alpha as 254.
- **What Java does instead.** Java holds alpha at exactly 255, as the work order requires, so in opaque
  mode 6 both endpoints must be odd.
- **Why that decides the metal-roughness result.** The map is smooth grayscale, so mode 6 decides it:
  the reference uses mode 6 for 260,859 blocks and Java for 26,418.

**The cut-outs lose binary alpha in the reference too:**
- **Fern:** 45,399 texels go from alpha 0 to 1, and 132,090 go from 255 to 254. Values 3, 4, 251 and 252
  also appear.
- **Grass:** intermediate alpha values from 28 to 243 appear inside the 0/255 cut-out. The log's maximum
  RGBA error is 206, and coverage changes by one texel.
- **Java** keeps every opaque and binary-alpha block exact.

With alpha ignored by the metric, Java was penalized for these guarantees, and the reference was never
charged for breaking them.

### Probes

The reviewer encoded the corpus with modified copies of `PlaneFit` and `BlockSearch` in a scratch
directory; nothing in the repository changed. Each switch is a one- or two-line change:
- **Opaque alpha unused:** on blocks whose source alpha is all 255, accept palette entries with alpha
  254 or 255, and leave alpha out of the error. This happens at `PlaneFit.java:209` and `:213`.
- **All partitions:** set `BEST` to 64 partitions (mode 0 is capped at 16 by its 4-bit ID), and enlarge
  the shortlist at `BlockSearch.java:16`.
- **More refinement:** 16 least-squares passes instead of 4.

The metric matches what each encoder is actually minimizing:
- **Sources without alpha:** RGB PSNR, with Java leaving opaque alpha unused, as the reference does.
- **Sources with alpha:** RGBA PSNR, with R, G, B and A weighted equally, and Java keeping its exact
  guarantees.

Gap = reference − Java, in dB.

| Image | Like-for-like metric | Reference | Gap as reported (RGB) | Like for like, as shipped | Like for like, all partitions |
|---|---|---:|---:|---:|---:|
| rock | RGB | 43.435 | 0.748 | 0.730 | 0.187 |
| wood | RGB | 48.715 | 0.412 | 0.347 | 0.091 |
| fabric | RGB | 43.450 | 0.641 | 0.601 | 0.235 |
| metal | RGB | 53.400 | 0.893 | 0.449 | 0.316 |
| fern | RGBA | 54.824 | 1.246 | 1.006 | 0.937 |
| grass | RGBA | 42.506 | 0.633 | 0.532 | 0.040 |
| leaves | RGBA | 43.535 | 0.215 | 0.200 | 0.075 |
| shrub | RGBA | 50.952 | 0.637 | 0.354 | 0.231 |
| rock-normal | RGB | 37.902 | 0.236 | 0.237 | 0.167 |
| wood-normal | RGB | 45.267 | 0.055 | 0.054 | −0.002 |
| metal-rough | RGB | 72.517 | 5.061 | 0.332 | 0.292 |
| fabric-rough | RGB | 52.169 | 0.869 | 0.325 | 0.287 |
| **Mean** | | | **0.970** | **0.431** | **0.238** |

**What the probes show:**
- **The metric difference accounts for 0.539 dB of the reported gap.** It doesn't mean Java's search is
  weaker.
- **The partition shortlist costs 0.193 dB.** `BEST` fits 8 ranked partitions. The ranking is a
  variance estimate that often misses the partition a full fit would choose.
- **Refinement passes are not the lever.** Sixteen passes changed no image by more than 0.002 dB.
- **Fern remains, at 0.937 dB.**
  - The reference uses mode 4 for 37,403 fern blocks; Java uses it for 3,217, even with all partitions.
  - Mode 4's colour endpoints have only 5 bits.
  - `PlaneFit.buildPalette` (`PlaneFit.java:188–200`) rounds each least-squares endpoint to its
    nearest code independently. Where quantization error dominates, that rounding loses most, which
    makes it the likely cause.
- **Without fern, the all-partitions mean is 0.174 dB.**

**Run time:** all 16 cores, 2048×2048 base level.

| Search | Seconds per image |
|---|---|
| As shipped (8 partitions) | 0.5 to 3.2 |
| All partitions | 1.8 to 12.3 |

## Code review

**Phase 4: decoder** (`Bc7Decoder.java`).
- Mode-4 index selection is correct (`:112`): selection 0 gives colour the 2-bit indices and alpha the
  3-bit ones.
- The anchor of the second index stream is texel 0.
- Rotation is applied after interpolation.
- Endpoints expand with p-bits, and a block with no mode bit decodes to zero.
- It decodes 3,145,728 reference blocks bit-exactly.

**Phase 4: encoder** (`BlockSearch.java`, `PlaneFit.java`).
- Bit packing is correct:
  - each subset is oriented so that its anchor's top index bit is clear;
  - mode 1's shared p-bit is written once per subset;
  - mode 4's index streams follow the selection bit.
- Partial blocks give outside texels zero weight, and their indices are zeroed before orientation.
- The search rules are sound:
  - error pruning (`BlockSearch.java:169`, `PlaneFit.java:222`) only rejects candidates that cannot
    win;
  - solid blocks use the exact mode-5 table;
  - opaque and binary alpha are enforced by palette exclusion, so they hold by construction.
- The weaknesses are those above: the ranked shortlist, and nearest-code endpoint rounding.

**Phase 5: cooker** (`TextureCooker.java`, `CookSettings.java`).
- Lifetimes are right:
  - the float chain and the BC7 input live in a confined scratch arena;
  - BC7 output and the RGBA8 path's quantized levels come from `Arena.ofAuto()`, so they outlive it.
- `MipGenerator.baseLevel` correctly factors out level 0's normal-map policy for `mipmaps=false`.
- `identity()` covers every byte-affecting component, and the reflection test enforces that.
- `NORMAL` and `DATA` are relabelled `LINEAR` at decode and again in `cook`, which is harmless.
- The golden PSNR for the 13×7 gradient is low (24.99 dB at level 1). That is expected: each channel
  is a steep planar gradient, and a 4×4 block can only interpolate along lines.

## Items

### CR7. BC7 alpha policy (roadmap TD8)

- **Where:** `Bc7Settings.java`, `BlockSearch.java:187`, `PlaneFit.java:209–216`, `TextureCooker.java:54`.
- **Evidence:**
  - Sources without an alpha channel have no alpha to keep, yet `BEST` gives up RGB quality to decode
    255.
  - On the as-shipped search, the cost averages 0.142 dB over the four albedo maps. It is 0.444 dB on
    painted metal, 0.544 dB on fabric roughness and 4.729 dB on metal roughness.
- **Fix:** add an alpha component to `Bc7Settings`.
  - **`PRESERVE`:** today's behaviour. Opaque blocks decode to 255, 0/255 blocks keep alpha exactly,
    and other blocks weight alpha 1.
  - **`NONE`:** the image has no alpha.
    - Every input alpha must be 255; otherwise throw `IllegalArgumentException`.
    - Alpha error is not counted.
    - Every decoded alpha is 254 or 255.
- **Cooker default:** `NONE` when the decoded source format has no alpha channel, and `PRESERVE`
  otherwise. This is TD8, which the owner may reverse; reversing it changes only this default and the
  goldens.
- **Acceptance:**
  - Under `NONE`, every decoded alpha is 254 or 255 at every quality and level, and an input with any
    alpha below 255 is rejected.
  - Under `PRESERVE`, the Phase 4 opaque and binary-alpha guarantees hold unchanged.
  - Javadoc and `docs/bc7-encoder.md` state both contracts.

### CR8. T-G1 compares like for like

- **Where:** `tools/bc7-compare/Compare.java`, `Metrics.java`, the work order's T2.
- **Evidence:** see "Why the gap measured 0.97 dB" above.
- **Fix:**
  - **Gate metric:** sources without alpha are scored by RGB PSNR, with Java under `NONE`. Sources
    with alpha are scored by RGBA PSNR (R, G, B and A weighted equally), with Java under `PRESERVE`.
    RGB PSNR stays in the report as a column.
  - **Alpha columns, for both encoders:**
    - opaque-source texels that don't decode to 255;
    - binary-alpha blocks whose alpha changed;
    - cut-out coverage;
    - maximum per-texel RGBA error.
- **Acceptance:**
  - T-G1 passes when the mean per-image gap is at most 0.2 dB and no image trails by more than 0.5 dB.
  - Stop and report if the mean exceeds 0.5 dB or any image exceeds 1.0 dB.

### CR9. `BEST` fits every partition

- **Where:**
  - `Bc7Settings.java:18` (`BEST(8, 4)`);
  - `BlockSearch.java:16` (an 8-entry shortlist) and `:142–158` (`select`).
- **Evidence:**
  - B2 asked that `BEST` reach every encoding the format allows.
  - The probe gains 0.193 dB from fitting all partitions, and nothing from more passes.
- **Fix:**
  - `BEST` fits every legal partition of every mode: 64, or 16 for mode 0.
  - `BALANCED` and `FAST` keep the ranked shortlist.
  - Fewer `BEST` refinement passes are allowed if measured to cost under 0.005 dB on the corpus.
  - Update the levels table in `docs/bc7-encoder.md` and the Javadoc.
- **Acceptance:**
  - The Phase 4 regression floors and hashes are re-recorded for `BEST`, and none goes down.
  - Determinism at parallelism 1 and 8 still holds.

### CR10. Quantization-aware endpoint search

- **Where:** `PlaneFit.java:188–200` (`buildPalette`) and `:230–260` (`refine`).
- **Evidence:** after CR9, fern still trails by 0.937 dB, and Java chooses mode 4 a tenth as often as the
  reference.
- **Fix:**
  1. Confirm the cause first with a per-block oracle. For blocks where the reference chose mode 4, 5 or
     7, compare Java's best error in that mode with the reference block's error.
  2. Add a search over quantized endpoints. Examples are trying the neighbouring codes of each endpoint
     channel after rounding, or bc7e-style index-range variants. Choose by measurement.
  3. Document it in `docs/bc7-encoder.md`.
- **Acceptance:**
  - Fern trails by at most 0.5 dB.
  - The corpus passes CR8's T-G1.
  - Report the cost in time.

### CR11. Native bc7e.ispc on the M4 Max

- **Where:** `tools/bc7-compare/Bc7Compare.java` (T1) and its README.
- **Evidence:**
  - **Why CMake fails:** the pinned `CMakeLists.txt:40` hardcodes `--target=sse2,sse4,avx,avx2`.
  - **Native build works:** the reviewer compiled the unmodified `bc7e.ispc` with ISPC 1.32.0, using
    `--arch=aarch64 --target=neon-i32x8 -O2 --opt=fast-math --opt=disable-assertions`, in about one
    second.
  - **The Docker timing is meaningless:** the Docker x86 build took 410 s of emulated time on metal
    roughness.
  - **What depends on it:** T-G2 and T-G3 need the real reference on the same machine.
- **Fix:**
  - **The build:** `--build-reference` gains a native arm64 bc7e path.
    - Compile `bc7e.ispc` for aarch64 NEON outside the source tree. Use whichever of `neon-i32x4` and
      `neon-i32x8` is faster, and record it.
    - Build the C++ from the same sources and defines that the pinned CMake uses.
    - Record every command, and leave the upstream sources unmodified.
  - **Where it's used:** for T-G1, T-G2 and T-G3 on the Mac, timed under the lock.
  - **The Linux build** stays documented as the source of the committed B3 fixtures.
- **Acceptance:**
  - Every native output decodes bit-exactly against its own unpacked PNG.
  - One full corpus run reports each image's PSNR difference from the Linux build; differences above
    0.05 dB are explained.

### CR12. Report corrections

- **Where:** `docs/benchmarks/`.
- **Fix:** write a new dated report from the native runs, with:
  - CR8's metric and alpha columns;
  - T-G1, T-G2 and T-G3;
  - a link to the 2026-12-05 report, stating that its stop figures were RGB-only and not like for like.

  Keep the old report unchanged as history.

### CR13. Commit the planning documents

In PR #7, commit:
- the uncommitted roadmap edit (O5, TD7, M17, approvals) and TD8;
- this review, linked from `docs/README.md`;
- the work order's amendments.

## Order

1. CR13.
2. CR7, then CR8.
3. CR11.
4. CR9, then CR10.
5. Re-run T-G1 on the native reference, then T-G2 and T-G3 under the lock, then CR12.
6. If T-G1 passes, mark PR #7 ready, merge it, and stop: that ends chunk 3. If it fails after CR10,
   stop and report.

## Noted, no action now

- **`COOK_VERSION` stays 1 until 0.1.0 ships.** Phase 5's goldens are re-recorded as the encoder
  changes. After the release, any change to cooked bytes bumps it.
- **The cooker opens a `ForkJoinPool` per level.** TD2 replaces that in M4.
- **`identity()` includes `alphaThreshold` for usages that ignore it.** That over-invalidates a cache
  but never under-invalidates it.
- **The reference's cut-out handling is a point in our favour.** `PRESERVE` keeps alpha-test coverage
  and binary alpha exactly where bc7e.ispc doesn't. The report should say so.
- **`BALANCED` remains the cooker default.** Its quality and speed against the reference come from
  T-G3, and M4 sets targets from them.
