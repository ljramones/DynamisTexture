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

### Alpha weighting (CR24)

For each colour channel form P = C × A as an exact unsigned 32-bit integer. Apply the
X weights to P and store H = (Σ wP + 8192) >> 14 at product scale. For the Y pass
let V = Σ wH. Its filtered product is V/W. Keep that fraction until division.

Use the signed, unclamped, filtered alpha as the divisor. In X retain the residual
r = Σ wA − W × h alongside the usual rounded horizontal alpha h. In Y compute
S = Σ wh and R = Σ wr. Then D = W × S + R is filtered alpha in units of 1/W².
If D is zero use the straight colour. Otherwise divide V × W by D, round to nearest
and clamp to [0,U]. For negative D, negate both operands before rounding. Output alpha
itself follows the straight two-pass rule. Keeping r distinguishes a small nonzero
divisor from a zero stored alpha, and preserves the colour of a single contributing texel.

### Filter widths

Each plan row certifies negative mass ≤ 4096, positive mass ≤ 20480 and absolute
mass ≤ 24576. These bounds apply to every partial sum even for repeated edge indices.
The table covers filter arithmetic. Coverage, normalisation, binary32 input and host
buffer addressing have their own width proofs below.

| Operation | Width | Bound and reason |
|---|---|---|
| Straight X and Y | signed 32 | The horizontal result is in [−16384,81919]. A vertical partial sum has magnitude ≤ 20480 × 81919 + 4096 × 16384, leaving room for the rounding bias. |
| Form P | unsigned 32 | At most 65535² = 4294836225. Widen without sign extension when multiplying by a weight. |
| Filter P, both passes | signed 64 | One identity tap can reach W × U². In X each partial sum has magnitude ≤ 20480 × U². After rounding, abs(H) ≤ ceil(1.25 × U²). In Y, abs(V) ≤ 24576 × ceil(1.25 × U²) < 2⁴⁷. |
| Alpha residual and Y reduction | signed 32 | −8192 ≤ r ≤ 8191 and abs(R) ≤ 24576 × 8192. S has the straight Y bound. |
| Final weighted division | signed 64 | abs(D) < 2⁴⁵ and abs(V × W) < 2⁶¹. Even an opaque identity sample has D = U × W². Both the sign correction and half-divisor rounding bias fit. |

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
