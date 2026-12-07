# 0.2.1 review (CR29–CR31 and the patch release)

Status: Reviewed 2026-12-07 at `main` `616037d` and the draft release `v0.2.1`.

**Verdict:**
- **CR29–CR31 and the release are accepted.** The reviewer published [0.2.1](https://github.com/ljramones/DynamisTexture/releases/tag/v0.2.1) on 2026-12-07 and checked the public download.
- **0.2.0's known issue is fixed.** Explicit BC1–BC3 now meet G6 under both hardware decoder models.

[Chunk 4 review](dynamistexture-m2-chunk4-review.md) · [G6 report](benchmarks/bc-colour-2026-12-07.md) · [Release notes](releases/0.2.1.md)

## What was verified

| Claim | Evidence |
|---|---|
| PRs #19, #20 and #21 merged as `8f95e6b`, `0409cc5` and `616037d` | `gh pr list --state all` |
| CI passed on each PR head and on `main` | Runs 47855738764, 47856063727, 47860188933, 47860554438, 47861796614 and 47862217548, all `success` |
| The annotated tag `v0.2.1` points at `616037d` | `git ls-remote origin 'refs/tags/v0.2.1^{}'` |
| Build and tests at the tag | The reviewer ran `mvn -B -ntp clean verify` with Temurin 25.0.4+7 under the benchmark lock: 1,174 tests, 0 skipped, Checkstyle 35, SpotBugs 0. |
| The bundle is reproducible | The reviewer's rebuild is byte-identical to the draft assets. The zip is `68032d88…a0ce737082`, and `SHA256SUMS` is `4a95f9d9…0330d55f99`. |
| CR30, the code | Equal-error ties go to the smaller largest-channel spread throughout the colour search:<ul><li>the solid-colour table and `fit`;</li><li>`evaluate`;</li><li>refinement, the neighbourhood search and the BC1 mode choice.</li></ul> Each accepted candidate strictly improves the (error, spread) pair, so the refinement and neighbourhood loops still terminate. No BC7, BC4 or BC5 code changed, so AUTO block payloads are unchanged. |
| CR30, the gates | The tie-break alone passes G6, with no penalty. The largest G6 deficit is +0.062 dB, on BC1 under AMD's model. Under NVIDIA's model, BC3's maximum gap moved from +4.20 dB to −0.0013 dB. G1 and G3 still pass, and BC3's ideal mean gap improved from −0.066 to −0.091 dB. |
| CR31 | Java keeps both cut-out masks exactly. Neither pinned reference CLI preserves one-bit alpha with any documented flag, so their rows are labelled "ignores alpha" and excluded. |
| Cook version 3 | `COOK_VERSION = 3`. All seven goldens are re-recorded, and `docs/cook-versions.md` has the version 3 column. |
| Release notes | The draft body equals `docs/releases/0.2.1.md`. |

## Publication

- **Published** on 2026-12-07T16:14:46Z (release id 472555835), with the notes as reviewed, the existing tag, and marked latest.
- **Public download:** both assets fetched without credentials returned HTTP 200 (4,605,569 and 98 bytes). The zip passes `shasum -a 256 -c SHA256SUMS` and is byte-identical to the reviewer's rebuild.

## Items

### CR32. Record 0.2.1 and commit the reviewer's documents

- Verify the public download yourself and record it in `docs/releases/0.2.1.md` or the roadmap, as for 0.2.0.
- Commit the reviewer's files and link the new ones from `docs/README.md`:
  - this review;
  - `docs/dynamisgpu-texture-chunk1-review.md`;
  - the edited `docs/dynamisgpu-texture-work-order.md` (GT10's denominator).

**Acceptance:**
- Your anonymous download passes `SHA256SUMS`.
- The docs PR has green CI.
