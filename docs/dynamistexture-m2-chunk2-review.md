# M2 chunk 2 review (Phases 2 and 3)

Status: Reviewed 2026-12-06 at `main` `7e2198d`.

**Verdict:**
- Phases 2 and 3 are accepted. Chunk 3 (Phase 4, the integer mip arithmetic) can start.
- CR22 and CR23 are small. CR22 goes with Phase 4, and CR23 with Phase 5's report.

[Work order](dynamistexture-m2-work-order.md) · [BC4/BC5 results](benchmarks/bc45-g2-2026-12-06.md) ·
[BC1–BC3 results](benchmarks/bc123-2026-12-06.md)

## What was verified

| Claim | Evidence |
|---|---|
| PR #12 merged as `058fba1` from `47b67b9`; PR #13 merged as `18a3bfc` from `b191fd7` | `gh pr view 12` and `gh pr view 13` |
| CI passed on both PR heads and both merges | Runs 47693285882, 47693846095, 47696121856 and 47696309815, all `success`. The status commit `7e2198d` passed on attempt 3 of run 47696511955, after two HTTP 429 responses from Maven Central (CR22). |
| The tests and static checks pass | The reviewer's own `mvn -B -ntp clean verify` at `7e2198d`, in a separate worktree, with `DYNAMIS_TEXTURE_REQUIRE_KTX=true`, under the benchmark lock: 1,144 tests, none skipped; Checkstyle 35; SpotBugs 0 |
| CR20 is done | `ef95303` moved BC7's search budgets into its encoder. `BlockQuality` is now format-neutral and points to `docs/bc-encoders.md`. The BC7 hashes are unchanged. |
| CR21 is done | `AlphaPolicy`'s Javadoc gives each format's behaviour under both policies, matching the Decisions. |
| The owner's `NORMAL` decision is committed | The Decisions on `main` say `BC5` (UNORM), with the evidence. |
| T2 matches the work order | `tools/bc7-compare` is gone, the manifest is at `tools/corpus/corpus.tsv`, and the derived inputs are hashed in `tools/corpus/format-inputs.tsv`. |
| The acceptance tests exist | **Phase 2:** `ScalarEncoderTest.bestMatchesAllEndpointPairsFor1024BlocksOfEachSign` (the optimality oracle) and `partialLevelsIgnorePaddingAndWorkerCount`. **Phase 3:** `ColourEncoderTest.allGraysAndSeventeenLevelGridMatchIndependentOrderedEndpointOracle`, `bc3BestMatchesConstrainedAlphaOracle` and `alphaContractsAndPartialEdgesAtEveryQuality`. **Regression guards:** `ScalarRegressionTest` and `ColourRegressionTest`. |
| The gate arithmetic | Recomputed from the report's table. BC1: the eight gaps average −0.0244 dB, with Java ahead on every image. BC3: the four average −0.0664 dB. |
| BC1 quality on rock, independently | The reviewer ran the pinned bc7enc_rdo (`-1 -r -L18 -f`; its log shows `bc1_mode: 3`, the rounding model) and Java `BEST` (`NONE`) through the public API, scoring both with `BlockDecoder`. Java scored 37.0940 dB and the reference 37.0904 dB, matching the report to four decimals. bc7enc_rdo's own log agrees: 37.090 dB. |

## Results

- **G2 (BC4 and BC5):** passed on all 16 UNORM inputs.
  - `BEST` is proven optimal by the oracle (1,024 blocks of each sign).
  - It matched or beat every bc7enc_rdo setting and Compressonator's best.
- **G1 (BC1):** Java `BEST` leads the better reference on all 8 gated images, by 0.024 dB on average.
  The bar was to trail by no more than 0.1 dB.
- **G3 (BC3):** Java leads on all 4 images, by 0.066 dB on average.
- **BC2,** report only: 0.26–1.19 dB ahead of Compressonator.
- **Normal maps:** BC5 beats BC7 clearly (mean angular error 1.23° against 2.02° on rock, and 0.42°
  against 0.78° on wood). UNORM beats SNORM, and the owner made it the default.

## Items

### CR22. Cache Maven dependencies in CI

**Where.** `.github/workflows/verify.yml:15` (`actions/setup-java@v4`, no `cache`).

**Evidence.** The status commit's CI needed three attempts because Maven Central returned HTTP 429
twice. Every run downloads every dependency.

**Fix.** Add `cache: maven` to `setup-java`.

**Acceptance.** A second run on the same commit restores the cache, as its log shows. **When:** with
Phase 4.

### CR23. Score BC1 cut-outs on opaque texels

**Where.** `docs/benchmarks/bc123-2026-12-06.md`, the fern and grass BC1 rows (10.66 dB against
46.93 dB), and the T3 report in Phase 5.

**Evidence.**
- Those rows score RGB under fully transparent texels.
- Our punch-through blocks decode those texels as transparent black, by design.
- The reference ignores the opacity mask, so the comparison measures something no renderer shows.

**Fix.** In T3, score BC1 cut-outs by RGB PSNR over the texels whose source alpha is 255. Put coverage
and changed binary blocks beside it, and keep the all-texel figure only as a labelled extra column.

**Acceptance.** The Phase 5 report has the opaque-texel column for every encoder.

## Noted, no action now

- **Speed is not measured yet.** Phase 5's T3 measures it. Codex cancelled an optional timing probe while
  it waited behind MeshForge's benchmark, which was correct.
- **M2's quality bar is met, and exceeded,** before speed work.
  - Java now leads both references on BC1, BC3 and BC4/BC5 at their highest settings.
  - On BC7 it trails bc7e.ispc by 0.18 dB.
