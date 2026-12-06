# M2 chunk 3 review (Phase 4): the MA4 stop

Status: Interim review, 2026-12-06, of draft PR #14 at `058ed6b`. The full chunk 3 review follows when
Phase 4 merges.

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
