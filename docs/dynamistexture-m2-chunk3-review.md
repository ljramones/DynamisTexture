# M2 chunk 3 review (Phase 4): the MA4 stops

Status: Interim review, 2026-12-06, of draft PR #14: first stop at `058ed6b` (CR24), second at `a43f9d7`
(CR25, below). The full chunk 3 review follows when Phase 4 merges.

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
