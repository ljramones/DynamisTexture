# M1 chunk 3 closeout review (Phase 5)

Status: Reviewed 2026-12-06 at `main` `8dbc836`.

**Verdict:**
- **Phase 5 is accepted, and chunk 3 is complete.**
  - CR7–CR15 are done and verified.
  - T-G1 and T-G2 pass, and T-G3 is published.
- **One fix comes before the release (CR16).** The cook goldens still score alpha that sources without
  alpha don't have, so their floors stopped guarding colour quality.
- **Chunk 4 (Phase 6, release 0.1.0) can start**, with CR16 and CR17 in its pull request.
- **The owner approved TD8 on 2026-12-06.** The cooker's alpha policy ships as built.

[Work order](dynamistexture-m1-work-order.md) · [Chunk 3 review](dynamistexture-m1-chunk3-review.md) ·
[Report under review](benchmarks/bc7-2026-12-06.md)

## What was verified

| Claim | Evidence |
|---|---|
| PR #7 merged as `8dbc836` from head `b7c6e53` | `gh pr view 7`: merged 2026-12-06T16:51:54Z |
| CI passed on the PR head and on `main` | Runs 47675399008 (PR, `b7c6e53`) and 47675619903 (push, `8dbc836`), both `success` |
| 785 tests, none skipped; Checkstyle 35; SpotBugs 0 | Local `mvn -B -ntp clean verify` at `8dbc836` in a separate worktree, with `DYNAMIS_TEXTURE_REQUIRE_KTX=true`, under the benchmark lock |
| The report's "encoder under test `f5b149b`" is the merged encoder | `git diff f5b149b 8dbc836 -- src/main` is empty |
| T-G1: mean gap 0.180272 dB, worst 0.408150 dB on fern | Recomputed from `bc7-2026-12-06.csv` |
| T-G2: 141.440 s native against 1048.083 s Java, a ratio of 7.41×; worst image metal at 9.75× | Recomputed from the CSV |
| The native wall-time method is sound | The reference times its encode with C `clock()` (`rdo_bc_encoder.cpp:497` and `:644`) around an OpenMP loop (`:508`). The report subtracts the one-thread non-encode overhead from each process's wall time. |
| The Java `BEST` single-thread run, which has no load samples, was undisturbed | At 2026-12-05 19:00 its process had used 72:54 of CPU in 72:57 elapsed. Its one-to-all speedups (12.0–12.2× on the uniform images) match `FAST` and `BALANCED`, which were load-checked. |
| `NONE` never rejects a cooked source without alpha | Probe: albedo, normal and roughness fixtures, cooked at `FAST` with mipmaps under every usage except `COLOR_CUTOUT`, every filter and every edge mode (54 cooks). None threw. |
| PR #8, outside the work order, is correct | It runs CI on pull requests and on pushes to `main`, which removed the double runs. Merge CI 47582478927 passed. |

The overnight failure Codex reported was a scoring step, not a measurement.
- At 00:37, `Compare curve` stopped on a missing `rock-ispc-u6-one.wall-seconds`. The highest-level native
  files had not yet been copied from the width trial into the scoring folder.
- Nobody noticed until about 10:50, so completion slipped by roughly ten hours. No data was lost.
- Long unattended chains need a check when they finish.

## Results

| Gate | Result | Limit |
|---|---:|---:|
| T-G1, mean gap behind bc7e.ispc `-u6` | 0.180 dB | 0.2 dB |
| T-G1, worst image (fern, RGBA) | 0.408 dB | 0.5 dB |
| T-G2, single-thread time ratio over the corpus | 7.41× | 10× |

Speed at matched quality, single-threaded, from T-G3:

| Java | Gate PSNR (dB) | Time (s) | Nearest ISPC | Gate PSNR (dB) | Time (s) | Java / ISPC |
|---|---:|---:|---|---:|---:|---:|
| FAST | 48.04 | 4.14 | u2 | 47.82 | 0.83 | 5.0× |
| BALANCED | 48.46 | 9.85 | u3 | 48.61 | 2.16 | 4.6× |
| BEST | 48.87 | 87.34 | u6 | 49.05 | 11.79 | 7.4× |

- Scalar Java against NEON SIMD costs roughly 5× at matched quality.
- Java `FAST` scores 0.42 dB higher than the best level of bc7enc's plain C++ encoder (47.62 dB), though
  it takes 4.14 s against 1.79 s.
- On binary alpha, Java beats bc7e.ispc outright: zero changed blocks, where bc7e.ispc changed 19,115 on
  fern and 24,340 on grass.

## Code review

- **CR7, the alpha policy.**
  - `BlockSearch.java:78` rejects any source alpha other than 255 under `NONE`.
  - `PlaneFit.java:270` keeps only palette entries that decode alpha to 254 or 255, and stops counting
    alpha error.
  - The constraint follows source channel 3, so it holds when a mode 4 or 5 rotation moves alpha into
    the colour plane.
  - The cooker chooses the policy from the decoded source format (`TextureCooker.java:54`).
- **CR9.** `BEST(64, 4)` (`Bc7Settings.java:27`). `select` stops at each mode's partition count, so mode 0
  fits all 16.
- **CR10.** `InteriorPalette` builds its tables once and covers every reachable pair of endpoint
  precision and index bits.
  - The interior search runs only in `BEST` (`PlaneFit.java:129`), only in modes 4 and 5, and only on
    clusters no wider than 32.
  - Every candidate is rescored on decoded bytes. It cost 3.94% of all-core time on fern.
- **`encodeModes` exposes the production search to the fern oracle.** It is package-private and
  commented. Acceptable.
- **Tools.** `NativeTime`, `TimingLoad` and `RepeatTimings` record both clocks, the overhead and every
  paired observation in the CSV. The owner approved the read-only `/bin/ps` sampling.

## Items

### CR16. Cook goldens score the channels the policy keeps

**Where.**
- `src/test/java/org/dynamisengine/texture/cook/CookGoldenTest.java:101–107`: the scoring loop.
- `:44`: the `V1_PSNR` floors.

**Evidence.**
- The loop scores all four bytes. Under `NONE`, the cooker's default for sources without alpha
  (`TextureCooker.java:54`), alpha may decode as 254 by design. So the score falls while colour improves.
- Phase 5 lowered the floors to match. Level 0, measured by the reviewer:

| Golden | RGB at `4254b64` (dB) | RGB at `8dbc836` (dB) | RGBA floor before (dB) | RGBA floor now (dB) |
|---|---:|---:|---:|---:|
| albedo | 52.657 | 53.569 | 53.906 | 52.938 |
| normal | 51.269 | 51.270 | 52.518 | 52.509 |
| roughness | 74.712 | ∞ (lossless) | 75.961 | 65.803 |

- A change that cost colour but brought alpha back to 255 would now pass.

**Fix.**
- Score RGB for sources without alpha, as T-G1 does, and RGBA for sources with alpha.
- Keep the check that decoded alpha is at least 254.
- Re-record `V1_PSNR` from the new scores.

**Acceptance.**
- `V1_SHA` is unchanged; cooked bytes don't move.
- The level-0 floors for albedo, normal and roughness match the `8dbc836` RGB column above to 0.001 dB.
- One-off check, reported in the PR: cooking the albedo golden with `PRESERVE` (52.657 dB RGB) fails its
  floor.

### CR17. Planning documents

- Commit the reviewer's edits:
  - this review, linked from `docs/README.md`;
  - the roadmap: TD8 approved on 2026-12-06, the M1 status and "Where it starts";
  - the work order: the chunk table and the Phase 5 status row.
- Rename PR #7 to drop "(stopped at T-G1)":
  `gh pr edit 7 --title "M1 Phase 5 — cooker and BC7 quality report"`.

## Order

1. CR17, then CR16, as the first commits on the Phase 6 branch.
2. Phase 6, R1–R3, as written.
3. Merge, then R4: tag, create the draft release, and stop. The owner publishes the release.

## Noted, no action now

- **Static row split.**
  - `Bc7Encoder.java:53` hands each worker a fixed band of block rows.
  - Images with uneven content scale worse. At `BEST`, shrub reaches 7.1× and fern 8.5×, against
    12.0–12.2× on the uniform albedo and normal maps.
  - M4, with TD2, should claim rows dynamically. Blocks are encoded independently, so output bytes don't
    change, and the identity test already compares worker counts.
- **The roughly 5× gap at matched quality** is M4's starting point for speed targets. M17's GPU path is
  the larger lever.
- **When M4 sets targets from T-G3, use medians, not means.**
  - Means carry outliers. One 1.889 s C++ u0 all-core run on wood-normal lifts that row's mean from
    0.114 s to 0.262 s.
  - The ISPC u0 all-core times are below the method's resolution.
  - The CSV's one-minute load averages of 20–193 during the Java all-core group don't reflect
    contention. CPU sampling put every outside process group at or below 1.22 cores. The all-core
    speedups held at about 12× whether the load reading was 19 or 144.
  - M4's report should explain that column or drop it.
- **`COOK_VERSION` bumps on any change to cooked bytes after 0.1.0 ships**, as the chunk 3 review noted.
