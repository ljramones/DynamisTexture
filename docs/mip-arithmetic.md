# Reproducible LDR mip arithmetic

This is the proposed CPU and GPU-2 contract for cook version 2. A device receives the
CPU plan as data. Only plan construction uses floating point. All coordinates below are
zero-based. Store four little-endian UNORM16 components per pixel in linear light and
straight-alpha order. Each level halves the preceding dimensions, truncating with a minimum
of one. Level zero participates in the chain.

## Input and output tables

Write U = 65535 and W = 16384. For positive denominators, nearest means
`floor(n/d + 1/2)`, including for signed numerators. Saturate only where specified.
Expand luminance to RGB, RG to (R,G,0), and missing alpha to U. Read the declared stride.
Linear byte codes multiply by 257. Linear 16-bit codes carry through. For sRGB colour,
upload tables for both bit depths containing nearest(U × IEC 61966-2-1 EOTF(code/max)).
Alpha and all normal-map channels bypass the EOTF. For binary32 input, first saturate
to [0,1] and round to UNORM16 (NaN yields zero), then use the 16-bit table if applicable.
SNORM source images are block-codec inputs and cannot be expanded as colour.

For UNORM8 return (255v + 32767) / U with truncation. For sRGB8 upload the 255
smallest integer inputs at which M1's OETF followed by eight-bit rounding reaches
codes 1 through 255. Return the count of thresholds ≤ v. Alpha always uses UNORM8.
For SNORM8 let s = 2v − U and return sign(s) × ((127 × abs(s) + 32767) / U).
These numerators fit signed 32 bits, with a maximum below 17 million.

## Filter plan and execution

Generate M1's exact box overlaps or its three-lobe Kaiser-windowed sinc (beta 4),
in increasing unfolded tap order. Normalize in that order using M1's StrictMath setup.
For each tap round W times its normalized weight to nearest. If the sum is short,
increment the taps with largest (exact scaled weight − rounded weight); if over,
decrement those with smallest such residual. Adjust a tap at most once. Ties use the
earlier tap, before CLAMP, WRAP or MIRROR maps its coordinate. Retain duplicate mapped
indices. An unchanged axis has one tap of weight W.

Apply the X rows, then the Y rows. On each pass accumulate in tap order and use
`(sum + 8192) >> 14`. Keep signed horizontal results. For straight channels
clamp after the vertical pass. The next level reads the raw result before coverage correction.

### Alpha weighting (CR24 and CR25)

For weighted RGB the plan quantizes the original normalized axis weights again at
F = 2²⁴, using the same residual and tie rules. Upload both tables. Straight colour
(including the zero-divisor fallback) and stored alpha use the original Q14 table.

Form P = C × A exactly in unsigned 32 bits. For each X row store the three products
H = floor((Σ fP + F/2)/F) and the exact alpha sum X = Σ fA. For each Y row let
V = Σ fH. The numerator and divisor for straight colour now both have scale F.
To represent the divisor exactly within signed 64 bits, split each X into
h = floor(X/F) and r = X mod F, with 0 ≤ r < F. Accumulate S = Σ fh and R = Σ fr.
The divisor is D = d + t/F with d = S + floor(R/F) and t = R mod F.

If d and t are both zero, use the straight channel. Otherwise round V/D to nearest
and clamp. Normalize the sign first, keeping the fractional part nonnegative. For
positive V and D the rounded output reaches code k precisely when
2V ≥ (2k−1)d + ceil((2k−1)t/F). The implementation starts with the clamped rounded
quotient using d alone as an upper bound (65535 if d is zero), and uses this comparison
to resolve any remaining half-code boundary. Thus V never needs an extra factor of F.

### Filter widths

Both quantized tables certify negative weight mass ≤ scale/4, positive mass ≤ 5 scale/4
and absolute mass ≤ 3 scale/2. These bounds include every partial sum, even with
repeated mapped indices. The remaining sections cover normals, coverage and binary32.

| Operation | Width | Range or bound |
|---|---|---|
| Q14 straight X and Y | signed 32 | Horizontal values lie in [−16384,81919]. Vertical partial sums have magnitude ≤ 20480 × 81919 + 4096 × 16384, leaving room for the bias. |
| Source product P | unsigned 32 | U² = 4294836225 at opaque white. Widen without sign extension before weighting. |
| Q24 filtering of P | signed 64 | One identity tap reaches F × U². X partial sums have magnitude ≤ 1.25 F U²; abs(H) ≤ ceil(1.25 U²). Therefore abs(V) ≤ 1.5 F × ceil(1.25 U²) < 2⁵⁷. |
| Q24 filtering of alpha | signed 64 | An identity tap on opaque alpha reaches F × U. abs(X) ≤ 1.25 F U; abs(h) ≤ 81919. abs(S) ≤ 1.5 F × 81919 and abs(R) < 1.5 F² < 2⁴⁹. Combining S with floor(R/F) gives abs(d) < 2⁴¹. |
| Final weighted division | signed 64 | 2 abs(V) < 2⁵⁸. The largest half-code multiplier is 131069. Its products with abs(d) and t fit below 2⁵⁸ and 2⁴¹ respectively. Adding the bias, normalizing signs and comparing the rounded boundary fit signed 64 bits. |

## Normals

Normalize the base and each subsequent filtered level after clamping. Decode the
three components as d = 2v − U. If S = Σ d² ≤ 3, emit (32768,32768,U).
This covers the half-code residual in each component at the unrepresentable midpoint.
Otherwise compute L = floor(sqrt(S × 2²⁸)) by integer square root. For each axis
write nearest(U × (L + d × 2¹⁴) / (2L)), saturated. Alpha passes through.
S can reach 3U², exceeding unsigned 32 bits. Its shifted radicand is below 2⁶².
The component numerator is nonnegative and below 2⁴⁸. Q14 length precision
keeps even short vectors from being divided by a length rounded to whole input units.

## Coverage

The host encodes a requested threshold as ceil(U × threshold). Count stored alpha
codes at or above it. For a scale k / 2²² compute
min(U, (alpha × k + 2²¹) >> 22). Consider 0 and 4 first, then the 24 successive
integer midpoints. If the candidate covers at least the target fraction it becomes
the upper endpoint, otherwise the lower. Minimize absolute coverage error and choose
the smaller scale on ties. Apply the winner to output alpha only. The maximum product
U × 2²⁴ exceeds 32 bits and fits in 40 unsigned bits.

Reduce counts exactly. For a level of n texels with b hits in the B base texels,
let t = n × b / B as an exact rational. Only ceil(t), floor(2t), and whether 2t
is integral are needed: of counts a and c, the greater is closer precisely when
a + c < 2t. At equality choose the smaller scale. The host can form these parameters
once per level with a wide product; a 65536-square base already exceeds a 32-bit
count. Counts fit signed 64 bits because each stored texel requires eight addressable
bytes. Buffer offsets and extents also require signed 64 bits for images above 2 GiB.

## Binary32 conversion

Use IEEE bits as integers. Nonpositive inputs, NaNs, subnormals and positive
exponents below −17 map to zero. Positive inputs ≥ 1 map to U. Otherwise the
explicit 24-bit significand times U is rounded by a shift of 23 minus the unbiased
exponent, with a half-unit bias. Even the significand for 0.5 gives a 39-bit
product, so use a 64-bit intermediate. The working buffers contain only UNORM16.
