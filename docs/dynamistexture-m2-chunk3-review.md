# M2 chunk 3 review (Phase 4)

Status: Reviewed 2026-12-06 at `main` `e7145a4`. Phase 4 merged as `25a580b`. The sections after this one
record the MA4 stops and their resolution (CR24–CR28).

**Verdict:**
- **Phase 4 is accepted.** The integer mip arithmetic is merged, passes the per-level gate, and is
  certified for devices.
- **`docs/mip-arithmetic.md` is accepted as GPU-2's contract.** The DynamisGPU brief can be handed over
  when DynamisGPU 2.0.0 and DynamisTexture 0.2.0 are both out.
- **Chunk 4 (Phases 5 and 6) can start.**

## What was verified

| Claim | Evidence |
|---|---|
| PR #14 merged as `25a580b` from `1fdfb6a`; the status commit is `e7145a4` | `gh pr view 14`: merged 2026-12-06T23:04:50Z |
| CI passed on the PR head, the merge and the status commit | Runs 47713118772, 47713986762 and 47714060372, all `success` |
| The tests and static checks pass | The reviewer's own `mvn -B -ntp clean verify` at `e7145a4`, in a separate worktree, with `DYNAMIS_TEXTURE_REQUIRE_KTX=true`, under the benchmark lock: 1,155 tests, none skipped; Checkstyle 35; SpotBugs 0 |
| MA4 | 456 combinations and 4,536 levels under CR28's per-level gate. The largest non-exempt per-level difference is one code. All 1,134 coverage checks pass. [Report](benchmarks/mip-cr28-2026-12-06.md) |
| MA5 | Checked-width assertions on every matrix input. A `java.lang.classfile` scan of the per-texel classes, with a floating-point canary proving the scanner detects violations. Identical working bytes at 1, 2 and 8 workers. |
| The block encoders are unaffected | The BC1–BC5 and BC7 regression hashes and the five version 2 cook goldens pass |
| The contract is complete enough for a device implementer | `docs/mip-arithmetic.md` (89 lines) gives the Q24 working format, conversion and quantization tables, weight quantization with the residual rule, both filter passes, alpha weighting, the exact floor square root for normals, the integer coverage search with exact tie rules, and a width proof whose largest intermediate is below 2⁵⁸ |

## MA6: speed

| Filter | Workers | 0.1.0 (ms) | Q24 (ms) | Ratio |
|---|---:|---:|---:|---:|
| BOX | 1 | 85.9 | 94.4 | 1.10× |
| KAISER | 1 | 215.1 | 243.7 | 1.13× |
| BOX | 16 | 40.1 | 36.6 | 0.91× |
| KAISER | 16 | 53.8 | 48.9 | 0.91× |

- **Most images:** about 10% slower on one thread, and about 9% faster with all cores.
- **Normal maps are the exception:** up to 5.1× slower, for example `rock-normal` with `BOX` at 16 workers,
  52 ms against 266 ms.
- **The cause:** `IntegerPixels.sqrt` (`src/main/java/org/dynamisengine/texture/mip/IntegerPixels.java:121`)
  is a 32-step bit-by-bit loop for every texel, followed by three 64-bit divisions.
- **Why it isn't blocking:** it adds about 0.2 s to a 2K normal map, whose BC5 encoding takes longer. It
  goes to M4 (below).

## Noted for M4

- **Faster exact normalization.** The integer square root should start from a close initial guess and
  correct it with exact integer checks, and should divide once per texel instead of three times.
  - A floating-point guess corrected to the exact floor root still gives identical bytes on any device.
    If M4 uses one, the MA5 scan needs a narrowly stated exception for it.
  - Otherwise use an integer Newton step seeded from a small table.
- **The general one-thread cost** of 64-bit integer arithmetic (about 10–13%) is also M4's to recover,
  together with dynamic row claiming and the Vector API.

## Final decision: MA4 passes under a per-level gate (CR28)

**What the full matrix showed** (draft PR #14 at `bf0a756`; CI run 47708913604 passed;
[report](benchmarks/mip-cr27-2026-12-06.md)):
- All 456 combinations ran twice, with byte-identical diagnostics.
- Of 6.45 billion codes, 1,273,793 differ from 0.1.0 by more than 1. CR27's exceptions cover all but
  178 codes and 3 coverage comparisons.
- **The 178 codes:** all are in `grass.png`, a cut-out treated as a normal map, under `KAISER`, levels
  2–7.
  - Each traces to an exempt, ill-conditioned level-1 texel (κ_n ≈ 5 × 10⁶) whose legitimately different
    value sits in a later texel's footprint.
  - Codex's independent replays show that the candidate's arithmetic reproduces the oracle's code exactly
    in all 178 when given the oracle's previous level.
  - So each step is correct; only the inputs differ.
- **The 3 coverage comparisons:** `leaves.png`, `BOX`, level 2, under each edge mode.
  - The target is 171,698.0625 hits. Q24 selects 171,699, a distance of 0.9375; 0.1.0 selects 171,697, a
    distance of 1.0625.
  - **The new arithmetic is closer to the target.**

**Why the gate was wrong, and the reviewer's error.**
- MA4 compared two whole pipelines of different precision across up to twelve levels of nonlinear
  filtering, normalization and division.
- An exempt value at one level is a legitimate input to the next, so end-to-end ±1 cannot hold. Adding
  exemptions could not fix that.
- For coverage, matching 0.1.0's choice is the wrong objective. The specification's objective is the
  target.

### CR28. Test each level's arithmetic, and judge coverage against its target

The work order's MA4 is rewritten:
- **Per-level gate:** feed the oracle's previous level, rounded to 24 bits, through the candidate's
  arithmetic, and hold each level to ±1 with CR27's two exceptions. That is exactly what the
  specification defines.
- **Coverage:** within one texel of the target, or at least as close as 0.1.0.
- **End to end:** differences are reported, not bounded.
- **The specification is settled.** A per-level violation is an implementation defect, which Codex fixes
  within the phase without stopping.

**Expected result.** Codex's replays already show the 178 codes passing the per-level gate, and the
coverage cases passing the target rule. Running the per-level gate across the full matrix confirms the
rest. MA4 then passes, and Phase 4 proceeds to MA5, MA6 and the merge.

## Fourth stop, and ending the stops (CR27)

**The stop.** `grass.png` under `NORMAL` usage, `KAISER` and `CLAMP`, level 1, texel (351, 15): red 74 in
0.1.0, and 77 under CR26. The filtered vector had a length of about 3 × 10⁻⁶. Normalizing each
implementation's vector in double precision reproduced its code, so this is the normalization's
ill-conditioning, not an arithmetic error. PR #14 is a draft at `4ca35ed`. GitHub CI (run 47705586661)
passed without the corpus; the local corpus run failed only here. CR26 resolved the three earlier texels:
- (55, 4) has κ = 1.00 and now matches exactly;
- (50, 21) has κ = 172.9, so it is exempt;
- (22, 26) has κ = 16.17, so it is exempt.

**Why the stops kept coming: the test design, which was the reviewer's.**
- MA4 demanded ±1 at every texel and stopped at the first failure.
- So each run uncovered just one more place where the answer is undefined: dividing by near-zero alpha,
  then normalizing a near-zero vector.
- The exemptions were added one symptom at a time.

### CR27. A complete exception rule, and no more stops for rounding

**Fix** (the work order's MA4 is rewritten):
- **The exceptions are complete.** The specification has only three operations whose result can be
  undefined:
  - colour divided by filtered alpha;
  - a normal divided by its filtered length;
  - coverage preservation's discrete search for a scale.

  Each now has one exception, using the same two tests for both divisions: the divisor is below 1/510,
  or the cancellation factor κ is over 16. Under coverage preservation, alpha answers to the coverage
  bound. Nothing else in the specification divides by data, so no new category can appear.
- **Run the whole matrix before reporting.** Collect every out-of-bound value with its diagnostics, rather
  than stopping at the first.
- **Fix defects without stopping.** A violation outside the exceptions is an implementation defect: fix
  it in the phase and continue. Stop only if the specification itself must change.

**Also before merge:** Checkstyle is at 37 warnings against the baseline of 35, and the roadmap's quality
gate says the count must not rise. Fix the two new warnings.

## Third stop and the resolution (CR26)

**The stop.** With `KAISER` and `CLAMP`, the leaf crop's level 2 texel (22, 26) gives green 3 in 0.1.0
and 1 in the candidate. Its alpha is 0.00456, above CR25's threshold. Codex's replay isolated the cause:
the candidate's level-1 **alpha**. Q24 weights on the oracle's own level-1 pixels give 3; substituting
only the candidate's level-1 alpha gives 1. PR #14 is a draft at `b937c3b`, and CI run 47704093575 failed
only on MA4.

**One cause behind all three stops.** The specification's 16-bit working values are about 256 times
coarser than the 32-bit floats 0.1.0 kept between levels. At low alpha that coarseness becomes a large
relative error, and dividing by alpha amplifies it:
- **First stop:** the premultiplied product, rounded to 16 bits.
- **Second stop:** the 2¹⁴ weights.
- **Third stop:** alpha stored at 16 bits between levels. At alpha 0.0046, one 16-bit step is a 0.3%
  error.

Near black, the sRGB curve turns small linear errors into whole codes. Patching each symptom would only
move the failure.

### CR26. Work at 24 bits throughout, with one decisive rule for undefined colour

**Fix** (the work order's MA1, MA3 and MA4 are rewritten to match):
- **Working values:** 24 fractional bits in signed 32-bit containers, for every channel and every level.
  That is 16 bytes per texel, the same memory as 0.1.0's float levels.
- **Weights and accumulators:** weights sum to 2²⁴, and products, accumulators and divisions are 64-bit.
- **Alpha weighting** is a single path: P = round(C × A / 2²⁴), filtered like any channel, then the
  colour is round(P × 2²⁴ / A).
- **Superseded:** this replaces CR24's and CR25's special cases. The specification becomes simpler: one
  scale and one path.
- **Width proof** (|v| ≤ 1.25 · 2²⁴ between passes, and the sum of absolute weights at most 1.25 · 2²⁴):
  - each pass stays below 2⁵⁰;
  - the division's numerator stays below 2⁴⁹;
  - normals' squared lengths stay below 2⁵⁰;
  - all fit signed 64 bits.
- **MA4:** ±1 everywhere, except alpha-weighted colour that is genuinely undefined:
  - **invisible:** alpha stores as 0 at 8 bits (CR25's threshold);
  - **cancelled:** the cancellation factor κ is over 16.

  Those texels are reported with no bound. Any other difference over 1 means a defect, and stops the
  phase.

**Why κ > 16.**
- At alpha of at least 1/510, a 24-bit step is a relative alpha error of at most about 1.5 × 10⁻⁵. κ
  multiplies it.
- At κ ≤ 16, the colour moves by at most about 2.4 × 10⁻⁴ in linear light. Even near black, where the
  sRGB curve is steepest, that is under one code. So a difference over 1 there cannot be rounding.
- Above 16, `KAISER`'s negative lobes cancel more than 94% of the alpha. The ratio then depends on noise
  in any implementation, including 0.1.0's.

**Acceptance.**
- MA4 passes under that rule on every crop, generated case and corpus image.
- The report lists the exempt counts, largest differences, and κ for the three texels that stopped
  Phase 4: (55, 4) Box, (50, 21) and (22, 26) Kaiser.
- All three are pinned as regression tests.
- MA5's checked-width mode covers the new 64-bit paths.

## Second stop (CR25)

**Verdict:**
- **The stop was correct, and Codex's diagnosis holds.**
  - With `KAISER` and `CLAMP`, the leaf crop's level 1 texel (50, 21) gives blue 214 in 0.1.0 and 218 in
    the candidate.
  - Its filtered alpha is about 2.9 × 10⁻⁶, a fifth of one 16-bit step and far below one 8-bit step.
  - Applying the 2¹⁴ integer weights to the oracle's own pixels in double precision also gives 218. So
    weight quantization causes the difference, not the integer arithmetic.
- **The texel stores alpha 0.** Its colour is the ratio of two near-zero sums, formed where `KAISER`'s
  negative lobes nearly cancel. A relative weight error of about 3 × 10⁻⁵ moves it by several codes, and
  0.1.0's double-precision value is no more correct than ours.
- **Fix both sides (CR25).**
  - Make the weighted path precise enough that visible texels stay within ±1.
  - Stop requiring ±1 where colour sits under alpha that stores as 0.

**Verified:** PR #14 is a draft at `a43f9d7`. Its CI run, 47702880398, failed only on MA4. The
specification's width table (`docs/mip-arithmetic.md`, lines 63–67) uses W = 2¹⁴, with a sum of absolute
weights of at most 1.25 W.

### CR25. Finer weights for alpha weighting, and a bound only where colour is visible

**Fix.**
- **Weights:** P and its divisor D use integer weights at a finer scale than 2¹⁴: at least 2²², ideally
  2²⁴, the largest scale the signed 64-bit width proof allows.
  - The current final division multiplies V by W (`abs(V × W) < 2⁶¹`) and would overflow at that scale.
    Restructure it so both operands share one scale.
  - Keep the 2¹⁴ path for unweighted colour and for stored alpha, which already pass.
  - Record the chosen scale and the new widths in the specification.
- **Bound:** MA4 keeps ±1 everywhere except colour under alpha weighting, where the oracle's filtered
  alpha before coverage scaling is below 1/510. That alpha stores as 0 at 8 bits. For those texels,
  report the count and the largest colour difference, with no bound.

**Acceptance.**
- MA4 passes on every crop, generated case and corpus image under that rule.
- The report lists the exempt counts for each combination.
- Regression tests pin texel (50, 21) and the earlier (55, 4).

**Why the threshold sits at the 8-bit step, not the 16-bit one.**
- A weight error δ moves the ratio by up to |δ| × Σ αᵢ |cᵢ − c̄| / A. It grows as A shrinks and as the
  weights shrink in precision.
- 2²⁴ weights make that shift 1,024 times smaller than 2¹⁴ weights do. 1/510 is the smallest alpha that
  still stores as at least 1 at 8 bits, so every visible texel keeps the full ±1 test.
- Below it, the texel is invisible on its own, and only the bleed under filtering remains.
- If MA4 still finds a difference over 1 above the threshold, **stop and report**. The reviewer will then
  look at conditioning directly, rather than at alpha alone.

## First stop (CR24)

**Verdict:**
- **The stop was correct.** The mismatch is real.
- **Its cause is a precision loss in the specification, not a flaw in the test.**
  `docs/mip-arithmetic.md` rounds premultiplied colour to 16 bits, which throws away most of the colour
  in nearly transparent texels.
- **Keep the ±1 bound and fix the arithmetic (CR24).** Then continue Phase 4.

## What was verified

| Claim | Evidence |
|---|---|
| PR #14 is a draft at `058ed6b`, and its CI failed on MA4 | `gh pr view 14` and run 47701057194 |
| The specification rounds the premultiplied product | `docs/mip-arithmetic.md` on `m2/phase-4`, line 38: "filter the three UNORM16 products nearest(C × A / U) alongside straight RGBA" |

## Why it fails

- **At alpha 1/255,** which is 257 in 16-bit units, the premultiplied value C × A / 65535 is an integer
  no larger than 257. Only about 8 bits of the colour survive.
- **After dividing by alpha,** the colour is accurate only to about ±0.5/257 ≈ 0.002 in linear light.
- **The sRGB curve amplifies that error.** Around blue 68 (linear 0.058), it spends roughly 590 codes per
  unit of linear light, so each rounding can cost about one code. Two filter passes give the two codes
  observed (68 against 70).
- **Darker colours fare worse,** up to about 6 codes near black.
- **Matters despite low alpha:** such texels are nearly invisible on their own. But their colour bleeds
  into neighbours under bilinear filtering of straight alpha, and they are exactly what alpha weighting
  exists to get right. So the arithmetic should be fixed rather than the test loosened.

## Items

### CR24. Keep premultiplied colour exact

**Where.** `docs/mip-arithmetic.md` (alpha weighting, line 38 onward) and its implementation. The work
order's MA1 is amended to match.

**Fix.**
- Keep the product P = C × A exact. Both factors are 16-bit, so P is below 2³²; never round it to 16
  bits.
- Filter P with the same integer weights, accumulating in signed 64 bits. With the sum of absolute
  weights at most 2¹⁵, each pass's sum stays below 2⁴⁸.
- Between the passes, round back to the product's scale (bias 2¹³, arithmetic shift 14).
- After the vertical pass, the colour is round(P / A), where A is the filtered alpha, unclamped. Divide in
  64 bits, rounding to nearest, and use M1's rule for a nonzero divisor, including a negative one, before
  clamping.
- These are the only 64-bit paths. Record them in the specification's width table, for DynamisGPU's
  `INT64` check.

**Acceptance.**
- MA4 passes with the unchanged ±1 bound on every crop, generated case and corpus image.
- A regression test pins the failing texel: the leaf crop, level 1, (55, 4), blue.
- A synthetic test covers alpha 1/255 and 2/255 under every colour code from 0 to 255, for both
  filters.
- **One exception to report rather than chase:** a remaining mismatch over 1 where the oracle's filtered
  alpha is within floating-point error of zero, or of a sign change. Show the values. The reviewer will
  decide whether it is an artefact of the double-precision oracle.
