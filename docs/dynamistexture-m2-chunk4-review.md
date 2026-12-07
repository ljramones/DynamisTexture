# M2 chunk 4 review (Phases 5 and 6, release 0.2.0)

Status: Reviewed 2026-12-07 at `main` `ef2bb9a` and the draft release `v0.2.0`.

**Verdict:**
- **Phases 5 and 6 are accepted.** The reviewer published [0.2.0](https://github.com/ljramones/DynamisTexture/releases/tag/v0.2.0) on 2026-12-07 and checked the public download.
- **One quality defect ships as a known issue.** Explicit BC1–BC3 encodes are fragile on NVIDIA and AMD hardware decoders (CR30). `AUTO` cooks never select those formats. The fix ships as 0.2.1.
- **Next:**
  - CR29 records the release and closes M2.
  - CR30 and CR31 make up 0.2.1.

[Work order](dynamistexture-m2-work-order.md) · [Chunk 3 review](dynamistexture-m2-chunk3-review.md) ·
[Milestone report](benchmarks/bc1-5-2026-12-06.md) · [Release notes](releases/0.2.0.md)

## What was verified

| Claim | Evidence |
|---|---|
| PR #15 merged as `ec13c45`; PR #18 merged as `ef2bb9a` | `gh pr list --state all`: both `MERGED` with those merge commits |
| CI passed on both PR heads and on `main` | Runs 47755936534 (PR, `1bdc812`), 47756184463 (push, `ec13c45`), 47849870742 (PR, `32db5d7`) and 47852033015 (push, `ef2bb9a`), all `success` |
| The annotated tag `v0.2.0` points at `ef2bb9a` | `git ls-remote origin 'refs/tags/v0.2.0^{}'` |
| Build and tests at the tag | The reviewer ran `mvn -B -ntp clean verify` with Temurin 25.0.4+7 under the benchmark lock: 1,173 tests, 0 skipped, Checkstyle 35, SpotBugs 0, `BUILD SUCCESS`. The build reports version `0.2.0`. |
| The bundle is reproducible | The reviewer rebuilt it with `PackageRelease.java` from the tag. The zip (`dc6c98df…defee3630`) and `SHA256SUMS` (`c274c0e4…96384d9c58`) are byte-identical to the draft assets. |
| A consumer on the module path cooks both slots | On the `main` CI run the consumer prints `Validated consumer-leaf.ktx2 as BC7_SRGB_BLOCK` and `Validated consumer-normal.ktx2 as BC5_UNORM_BLOCK`. |
| C1, cook settings | `CookSettings.quality` replaces `bc7Quality`. `Format` has `AUTO` and the nine explicit formats. BC4 and BC5 reject colour usages. `resolve` maps COLOR and COLOR_CUTOUT to BC7, NORMAL to BC5 UNORM, and DATA to BC4 for one channel and BC7 otherwise. |
| C2, quantization | `Quantize.to8` writes R8, RG8 and both SNORM targets with the symmetric rule. `toCutoutRgba8` thresholds working alpha at ceil(Q × threshold), as `docs/mip-arithmetic.md` encodes it. BC1 under COLOR rejects non-binary source alpha. |
| C3, goldens | There are seven version 2 goldens. Normal and roughness are re-recorded under `AUTO` (BC5 and BC4); leaf-bc1 and gradient-bc3 are new. Each level is decoded with `BlockDecoder` and scored, and the normal golden checks angular floors at every level. `docs/cook-versions.md` lists both versions. |
| C4, contract | `docs/material-slots.md` covers each usage and format, Z reconstruction for both BC5 forms, opacity from the material (TD8) and `BC1_RGB`'s black entry. |
| T3, G4 and G5 | `docs/benchmarks/bc1-5-2026-12-06.md` and its CSV cover 676 observations. G4: all 30 ratios are at most 10×; BC2 and SNORM are reported without a ratio. G1–G3 pass on the final code. |
| CR23 | BC1 cut-outs are scored on opaque texels, with coverage and changed blocks. CR31 covers the reference rows. |
| Release notes | The draft body equals `docs/releases/0.2.0.md` at the tag. They include the slot table and the normal-map contract. |

**Accepted decisions:**
- **BC1 under COLOR with a binary mask** thresholds reduced levels at 0.5, as `docs/material-slots.md` states.
- **The CI rebuild under Temurin 25.0.5+2** gives a different digest. The release records 25.0.4+7, and the reviewer's rebuild with it matched.

## Publication (rule 13)

- **Published** on 2026-12-07T15:28:42Z with `gh api -X PATCH …/releases/472492925`:
  - `draft: false`, `make_latest: true`, on the existing tag;
  - release id 472492925.
- **Notes:** `docs/releases/0.2.0.md` plus one "Known issue" section, placed before "Install" (CR30):

  > Explicit BC1, BC2 and BC3 encodes can lose more quality than the reference encoder on NVIDIA and AMD hardware decoders, mainly in flat areas: on one BC3 cut-out under NVIDIA's decoder model, 4.2 dB below bc7enc_rdo. The cause is the choice among equally good endpoint pairs. AUTO cooks use BC7, BC5 and BC4 and are unaffected. The fix is planned for 0.2.1.

- **Public download:** both assets were fetched without credentials, and both returned HTTP 200:
  - `dynamis-texture-0.2.0-maven.zip`, 4,605,032 bytes;
  - `SHA256SUMS`, 98 bytes.

  `shasum -a 256 -c SHA256SUMS` passes, and the zip is byte-identical to the reviewer's rebuild.

## Items

### CR29. Record the release and close M2

**Fix:**
- **`docs/releases/0.2.0.md`:** add the "Known issue" section above, so the file matches the published body.
- **`docs/dynamistexture-m2-work-order.md`:**
  - Phase 6 status row: merge commit `ef2bb9a`.
  - The publication facts listed above.
  - A link to this review.
- **`docs/dynamistexture-roadmap.md`:** set M2's status to: **Done.** [0.2.0](https://github.com/ljramones/DynamisTexture/releases/tag/v0.2.0) released 2026-12-07 from `ef2bb9a`; [chunk 4 review](dynamistexture-m2-chunk4-review.md).
- **`docs/README.md`:** link this review.
- **Public download:** verify it yourself and record the result.

**Acceptance:**
- Your own anonymous download passes `SHA256SUMS`.
- The merged docs PR has green CI.

### CR30. Make BC1–BC3 colour robust on hardware decoders

**Where:**
- `src/main/java/org/dynamisengine/texture/bc/SolidColour.java:38` (table ties) and `:69` (`fit` ties).
- `ColourSearch.evaluate` (`ColourSearch.java:309`) and its callers that keep the first of equal errors.

**Evidence.** Each pair below is the drop from the ideal model to NVIDIA's model, Java BEST against rgbcx L18 (milestone CSV):

| Image | Java BEST drop | rgbcx L18 drop |
|---|---:|---:|
| BC3 fern | 5.25 dB | 0.99 dB |
| BC3 shrub | 1.73 dB | 0.35 dB |
| BC1 metal | 1.38 dB | 0.27 dB |
| BC1 metal-rough | 1.28 dB | 0.89 dB |

- On fern, rgbcx ends 4.20 dB ahead of Java under NVIDIA's model, and 0.94 dB ahead under AMD's. The medians hide this.
- **Cause.** The solid-colour table packs `(error << 12) | (a << 6) | b` and keeps the minimum. Among equally good pairs it therefore picks the lowest codes, often the widest pair. `fit` tries relation 0 first and keeps the first of equal errors.
  - A reviewer probe of `fit` on grey targets in four-colour mode found a mean largest-channel spread of 115.8 levels, and 255 at most.
  - Grey 101 stores green and blue endpoints 231 levels apart, to hit the 1/3 point exactly.
  - Any decoder whose interpolation differs from the ideal model misses by an amount that scales with that spread.
  - rgbcx adds a spread penalty to its single-colour tables (`abs(hi − lo) × 3 / 100`).

**Fix, in order. Measure after each step:**
1. **Table ties.** On equal squared error, prefer the smaller expanded spread |expand(a) − expand(b)|, then the current order. Do the same in `fit`: on equal total error, prefer the smaller largest-channel spread. The ideal-model error is unchanged.
2. **Search ties.** Wherever the colour search keeps a candidate on equal error (`evaluate`, refinement and the neighbourhood search), prefer the smaller largest-channel spread.
3. **Penalty, only if G6 still fails.** Add a bounded spread penalty to the solid-colour table, in the style of rgbcx. Report the ideal-model cost of each weight tried, and keep G1 and G3 passing.

**Acceptance:**
- **G6 (new).** Measure on G1's eight BC1 inputs and G3's four BC3 inputs.
  - Use the NVIDIA and AMD decoder models separately.
  - Java BEST's gap to rgbcx L18 under the same model must be at most 0.1 dB on average and 0.3 dB at most, with the gap measured as in G1.
- **Other formats.** Report BC2, and the two BC1 cut-outs on opaque texels, under all three models.
- **Gates and hashes:**
  - G1 and G3 still pass under the ideal model.
  - BC7 and BC4/BC5 encoder hashes are unchanged (rule 14).
- **No stop.** If G6 is not met after step 3, land the best variant, report the numbers and continue to the draft. The reviewer decides at review.

### CR31. Make the cut-out reference rows meaningful

**Evidence.** In the CR23 table the references don't honour the mask:
- **rgbcx L18:** decoded coverage is 100% on fern and 97% on grass, against a source of about 15%.
- **AMD s0r2:** decoded coverage is 0%, with opaque RGB at 11.15 and 7.80 dB. That is the result of a wrong alpha option, not a weak encoder.

**Fix:**
- From each tool's usage text, find its BC1 one-bit alpha options. That is Compressonator's alpha threshold and DXT1 alpha options, and bc7enc_rdo's if it has any.
- Rerun fern and grass.
- If a tool can't encode one-bit alpha, label its rows "ignores alpha" and leave it out of the opaque comparison.

**Acceptance:**
- Each kept reference row's decoded coverage equals the source coverage.
- Otherwise the row says why it can't.

### Order

1. **CR29:** a docs PR now. That closes M2.
2. **CR30 and CR31:** one PR. Cooked bytes for explicit BC1–BC3 change:
   - `COOK_VERSION` becomes 3;
   - re-record every golden, since the writer string changes;
   - add a version 3 column to `docs/cook-versions.md`.
3. **Release 0.2.1,** as Phase 6:
   - two identical builds, with the JDK recorded;
   - the consumer smoke test;
   - notes with the G6 table and cook version 3;
   - merge, tag `v0.2.1`, create the **draft** release and stop.

   The reviewer publishes it.
