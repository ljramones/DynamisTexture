# M3 chunk 1 review (Phases 1 and 2)

Status: Reviewed 2026-12-07 at `main` `0b17cce`.

**Verdict:**
- **Phases 1 and 2 are accepted.**
- **`docs/hdr-arithmetic.md` is accepted** as the contract for HDR mips, including a later GPU implementation.
- **Chunk 2 (Phases 3–5) may start.** One specification addition, CR34, goes in its first PR.

[Work order](dynamistexture-m3-work-order.md) · [HDR arithmetic](hdr-arithmetic.md)

## What was verified

| Claim | Evidence |
|---|---|
| PRs merged | #23 as `f66c522`, #24 as `6201397` and #25 as `0b17cce`, each `MERGED` |
| CI passed on each PR head and on `main` | Runs 47871289234, 47871635639, 47876031079, 47876322169, 47879243740 and 47879735329, all `success` |
| Build and tests | The reviewer ran `mvn -B -ntp clean verify` at `0b17cce` with Temurin 25.0.4+7, under the benchmark lock: 1,294 tests, 0 skipped, Checkstyle 35, SpotBugs 0. |
| Rule 14 | No `bc/` source, `Bc7EncoderTest` or `colour-regression.tsv` changed. `BlockDecoderTest`'s enum filter now leaves out BC6H, whose decoder comes in Phase 3. |
| Rule 15 | `MipGenerator`, `MipPlan`, `Quantize`, `IntegerFilter`, `IntegerCoverage` and `AxisWeights` are unchanged. `IntegerPixels.expand` gained one branch, for the new `RGBA16_SFLOAT` input; every existing format behaves as before. The only change to `docs/mip-arithmetic.md` is CR33's sentence. See CR34. |
| H1 and H2 | `RadianceDecoder` and its 176-line test cover the eight orientations, the three scanline encodings, mixed rows, the required widths, the exponent extremes, the round trip and 10,000 mutations. `Images.requireFinite` names x, y and the channel. |
| T1 | Six CC0 Poly Haven 2K HDRIs are in `corpus.tsv` with URLs and hashes:<ul><li>kloofendal: direct sun, peak 73,218;</li><li>overcast_soil;</li><li>brown_photostudio_02: interior;</li><li>shanghai_bund: night;</li><li>studio_small_09;</li><li>venice_sunset.</li></ul>The LDR oracle test now leaves out the `hdr` rows. |
| F2, the code | `HdrMipGenerator.pass` computes `sum += weight * sample` in `float` with weights w × 2⁻²⁴. Java rounds the product and the sum separately, as specified. Rows are independent, so the worker count can't change bytes. The input range is checked against `Float.MAX_VALUE × 4/9`, and each stored level for finiteness. |
| F3, the code | **Binary16:** clamps to ±65504, then `Float.floatToFloat16`, which rounds to nearest even and keeps −0. **11- and 10-bit unsigned floats:** `Math.rint` of an exact `scalb`, with the significand carrying into the exponent and subnormals below 2⁻¹⁴. **RGB9E5:** `Math.getExponent` gives an exact floor(log₂), then `floor(x + 0.5)` and the 512 bump, as EXT_texture_shared_exponent specifies. |
| F2 and F3, the tests | Both reference evaluations use `BigDecimal`:<ul><li>`HdrMipTest` rounds each product and each sum separately.</li><li>`HdrRoundingTest` builds dyadic exact values.</li></ul>Neither reuses the production arithmetic. |
| The subnormal exception | 2:1 BOX can't keep the smallest subnormal constant: half of 2⁻¹⁴⁹ rounds to 0. The specification and a test record it. This corrects the work order's acceptance line, not the code. |
| F4 | The six descriptors match `ktx create` 4.4.2, and the crop validates in all four float formats (`Ktx2ValidationTest`). |

## Items

### CR34. Specify the binary16 input to the Q24 path

- **Where:** `docs/mip-arithmetic.md`, "Conversion and quantization".
- **Evidence:**
  - `IntegerPixels.expand` now accepts `RGBA16_SFLOAT`.
  - Sign bit set: 0.
  - Exponent ≥ 15: Q.
  - Otherwise: f for subnormals, and (1024 + f) << (e − 1) for normals. Both are exact.
  - sRGB-labelled input then goes through the same sRGB16 interpolation as binary32.

  The specification describes binary32 and Q24 only. GPU-2 implements this specification, and the new input is outside it.
- **Fix.** Add after the binary32 sentence: "Binary16 converts exactly: a set sign bit gives 0, an exponent field of 15 or more gives Q, and otherwise the code is f for a subnormal or (1024 + f) << (e − 1). sRGB-labelled binary16 then interpolates the sRGB16 table like binary32."
- **Nit:** add the level index to `HdrMipGenerator.checkRange`'s message for reduced levels.
- **Acceptance:** a docs and message-only change; existing tests pass.

## Notes for later

- **GPU HDR mips.** The specification requires gradual underflow. A GPU implementation must preserve binary32 subnormals and disable contraction, or refuse.
- **GPU-2.** It doesn't yet know the `RGBA16_SFLOAT` Q24 input. When DynamisGPU moves to 0.3.0, it implements CR34's rule or refuses that format.
- **When the GPU work order comes.** The follow-on work order (HDR mips, plus BC6H decoding, which is integer-only) is written once 0.3.0 is released. Both need it.
