# Reproducible LDR mip arithmetic

The CPU builds the plan for CPU and GPU-2 execution. All texel work uses integers.
Let Q = 2²⁴. A linear `RGBA32_Q24` texel consists of four little-endian signed int32
values in RGBA order, with 0 and Q representing 0 and 1. Each level halves each axis,
truncating with a minimum of one. Store straight colour and alpha at this precision
for the entire chain.

## Conversion and quantization

Round to nearest, with ties toward positive infinity unless SNORM's sign rule applies.
Map a linear n-bit code to floor((code × Q + floor(max/2)) / max), max = 2ⁿ − 1.
For sRGB colour the CPU uploads a table of round(Q × EOTF(code/max)) at each integer
source depth. Expand luminance to RGB, RG to (R,G,0), and missing alpha to Q. Alpha
and normal maps bypass the EOTF. Clamp binary32 to [0,1], mapping NaN to zero, and
round its significand to Q24 by a biased integer shift.
Binary16 converts exactly: a set sign bit gives 0, an exponent field of 15 or more gives Q, and otherwise the code is f for a subnormal or (1024 + f) << (e − 1). sRGB-labelled binary16 then interpolates the sRGB16 table like binary32.
Q24 inputs are clamped to [0, Q]; codes in range are kept.
For sRGB-labelled binary32 or Q24, interpolate the sRGB16 table at the Q24 position
using a rounded fixed-point fraction. SNORM source expansion is outside the mip API.

UNORM8 is (255v + Q/2) >> 24. For sRGB8, upload the 255 smallest Q24 values where
M1's OETF and eight-bit rounding reach codes 1 through 255. Count thresholds ≤ v.
For SNORM8, s = 2v − Q; return sign(s) × ((127 × abs(s) + Q/2) >> 24).

## Taps and filtering

Build M1's exact box overlaps or its three-lobe Kaiser-windowed sinc (beta 4) in
unfolded tap order. Normalize with the same StrictMath setup, then round each weight
times Q. Distribute a positive residual to the largest (exact − rounded) remainders,
or a negative residual to the smallest, taking earlier taps on ties. Keep repeated
indices after CLAMP, WRAP or MIRROR mapping. Every row sums to Q.

Use signed 64-bit products and partial sums. Filter horizontally, then vertically.
Each pass produces floor((Σ wv + Q/2) / Q) by arithmetic shift. Keep horizontal
results signed. For weighted colour also filter P = (C × A + Q/2) >> 24 through
both passes. With a nonzero filtered alpha divide filtered P × Q by filtered A,
rounding to nearest. Negate both operands for a negative divisor. For zero use the
filtered straight channel. Clamp to [0,Q] at the output. The next level reads this raw
level before any coverage correction.

## Normalization and coverage

Normalize base and filtered normal maps in linear space. Decode d = 2v − Q and
let S = Σ d². For S = 0 return (Q/2,Q/2,Q). Otherwise choose the largest k ≤ 24
for which S × 2²ᵏ fits a positive signed long. Compute L = floor(sqrt(S × 2²ᵏ))
by integer square root, then encode each component as
round(Q × (L + d × 2ᵏ) / (2L)), saturated. Keep alpha.

Encode the coverage threshold as ceil(Q × threshold). Count alpha codes meeting it.
For scale t / 2²² use min(Q, (A × t + 2²¹) >> 22). Test 0 and 4 first, then
24 integer bisection midpoints. Minimize absolute coverage error, choosing the smaller
scale on ties. Compare counts exactly: for n level texels and b hits among B base
texels, target = nb/B. Between counts a < c, choose c if a+c < 2 × target and a if
greater. At equality choose the smaller scale. Host setup computes ceil(target),
floor(2 × target) and whether twice the target is integral. Correct output alpha only.

## Width proof

Setup certifies the negative mass of each row ≤ Q/4. Positive mass is ≤ 5Q/4,
absolute mass ≤ 3Q/2. These conservative bounds cover partial sums and repeated indices.

| Intermediate | Bound and representation |
|---|---|
| Channels, taps and rounded intermediates | Signed int32. The horizontal interval is [−Q/4,5Q/4]. A rounded vertical result has magnitude ≤ 1.875Q + 1. |
| Filter product and accumulation | Signed int64. X partial sums have magnitude ≤ 1.25Q². Y partial sums have magnitude ≤ 1.875Q². The rounding bias leaves both below 2⁵⁰. |
| Premultiply and unpremultiply | C × A ≤ Q². The unclamped filtered P times Q and its half-divisor bias have magnitude below 2⁴⁹. Round in int64 before clamping or narrowing. |
| Conversion | Scaling a 16-bit input is below 2⁴⁰; interpolating two table entries is at most Q². Eight-bit quantization products plus bias are below 2³³. Binary32 conversion shifts a 24-bit significand. |
| Normals | abs(d) ≤ Q and S ≤ 3Q² < 2⁵⁰. The leading-zero count limits the shifted radicand to signed int64. L and abs(d × 2ᵏ) are below 2³², so the biased component numerator is below 2⁵⁸. |
| Coverage | t ≤ Q, so A × t ≤ Q². Counts fit signed int64 because each texel occupies 16 addressable bytes. Exact host setup uses a wide product for nb. |
| Addressing | Signed int64 byte offsets and checked allocation sizes permit buffers larger than 2 GiB. |

## Oracle gate

Compare level zero directly with v0.1.0. For each reduced level, round the oracle's
previous raw working level to Q24 and run one candidate filtering step. Compare
its stored eight-bit codes with the oracle at that level, with an absolute limit of
one. Evaluate both division exceptions using the oracle's real weights w = wx × wy.

- Alpha-weighted RGB is exempt when the oracle's signed filtered alpha before coverage
  is below 1/510 or when κ_α = Σ |w| α / |Σ w α| exceeds 16.
- Normal components are exempt when the filtered length before renormalization is
  below 1/510 or when κ_n = Σ |w| ‖n‖ / ‖Σ w n‖ exceeds 16.
- Under coverage preservation, judge alpha by the count of texels meeting the threshold.
  At each level its distance from the target must be at most one texel or at most
  the oracle's distance. Use the original base coverage for every replay.

A positive numerator over zero gives infinite κ. An empty footprint has κ = 0.
Record every code difference above one with its classification and check coverage at
each level. Report end-to-end differences separately, including counts and largest
differences for overlapping exceptions. The end-to-end comparison has no bound.
