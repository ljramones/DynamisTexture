# M1 chunk 4 review (Phase 6, release 0.1.0)

Status: Reviewed 2026-12-06 at `main` `fe268b8` and the draft release `v0.1.0`.

**Verdict:**
- **Phase 6 is accepted. The draft release is ready for the owner to publish.**
- Before publishing, add one sentence on the alpha contract to the release notes (CR18).
- After publishing, Codex verifies the public download and records it (CR19). That ends M1.

[Work order](dynamistexture-m1-work-order.md) · [Chunk 3 closeout review](dynamistexture-m1-chunk3-closeout-review.md) ·
[Release notes](releases/0.1.0.md)

## What was verified

| Claim | Evidence |
|---|---|
| PR #9 merged as `fe268b8` from head `9afee04` | `gh pr view 9`: merged 2026-12-06T17:34:07Z |
| CI passed on the PR head and on `main` | Runs 47679624632 (PR, `9afee04`) and 47679896830 (push, `fe268b8`), both `success` |
| Annotated tag `v0.1.0` on `origin` points at `fe268b8` | `git ls-remote --tags origin`: tag object `8c5711b`, which peels to `fe268b8` |
| The draft release carries the bundle and `SHA256SUMS` | GitHub reports asset digest `sha256:1836e6c2…3a517d22c7` for the zip. The downloaded zip passes `shasum -a 256 -c SHA256SUMS`. |
| The bundle is reproducible | The reviewer rebuilt it from `v0.1.0` in a separate worktree (`mvn -DskipTests clean package`, then `PackageRelease.java`) with Temurin 25.0.4+7. The zip and `SHA256SUMS` are byte-identical to the draft assets. |
| The bundle's contents match R1 | Five entries: `install.sh` (0755), and the jar, sources jar, javadoc jar and POM (0644), all stamped 2026-12-05 00:00. `install.sh` is MeshForge's installer function with only the artifact line changed. |
| The library has no native code or runtime dependencies | The jar holds module `org.dynamisengine.texture@0.1.0`, which requires only `java.base`, exports six packages and keeps `internal.*` unexported. There are no native libraries. The POM's only dependency is JUnit at test scope, and its enforcer bans compile and runtime dependencies. |
| A plain Maven consumer works from the published install steps | The reviewer installed the `dynamis-parent` 1.0.1 bundle (digest checked against its release) and this bundle into an empty Maven repository. A separate Maven project declaring only `dynamis-texture:0.1.0` and `requires org.dynamisengine.texture` built against it, and resolved only the one jar at runtime. Run on the module path, it cooked the albedo (`COLOR`) and leaf (`COLOR_CUTOUT`) fixtures, and both passed `ktx validate --warnings-as-errors` with KTX-Software 4.4.2. |
| CR16 | `CookGoldenTest` scores RGB for sources without alpha and RGBA otherwise, and checks alpha ≥ 254. All five `V1_SHA` values are unchanged. The level-0 floors are 53.568834 (albedo), 51.270239 (normal) and ∞ (roughness), matching the closeout review. Codex reports that `PRESERVE` on albedo (52.657 dB) fails the floor. |
| CR17 | Commit `52be040` carries the closeout review, its index link, the TD8 approval and the status edits. PR #7 is renamed. |
| The release notes match the release | The draft body equals `docs/releases/0.1.0.md`. The pinned `dynamis-parent` digest `255cb285…ed761bff` matches that release's asset. |

## Items

### CR18. State the alpha contract in the release notes

**Where.** The draft release body, and `docs/releases/0.1.0.md`.

**Evidence.**
- The notes say the cooker selects `NONE` for sources without alpha, but not what `NONE` means.
- TD8 asks renderers to take opacity from the material. This is the first release where that rule
  applies.

**Fix.** Add after the sentence that ends "and PRESERVE otherwise.":

> With NONE, decoded alpha may be 254 or 255, so take opacity from the material, not from the alpha of
> a texture cooked without alpha. Sources with alpha keep it exact in every 4×4 block whose alpha is
> only 0 and 255.

- The owner can add it when publishing.
- Codex mirrors it in `docs/releases/0.1.0.md` in CR19's pull request.
- The tag doesn't move.

### CR19. Verify the public download and close M1

**After the owner publishes:**
- Download the public assets without authentication. Check the zip against `SHA256SUMS`, and check
  both digests against this review.
- In the work order's Phase 6 status row, record the merge commit `fe268b8` in place of "Merge record".
  Add the public-download check and the building JDK (Temurin 25.0.4+7).
- In one small docs pull request, commit those changes, CR18's notes sentence, this review and its link
  from `docs/README.md`.
- Stop and report.

## Noted, no action now

- **Reproducing the bundle needs the same JDK build.** Linux CI, on a different JDK patch release,
  reproduced its own zip twice but with a different digest. Recording the building JDK (CR19) lets
  anyone reproduce the published digest.
- **Neither the jars nor the bundle contain `LICENSE` or `NOTICE`.** This matches MeshForge's releases,
  so it is an ecosystem convention, not a DynamisTexture slip. Apache 2.0 asks redistributors to pass
  both on, and shipping them in `META-INF/` is the usual way to make that easy. It is best fixed once, in
  `dynamis-parent`, for every library. That repository belongs to the restructure session.
- **`main` stays at version 0.1.0** until the next milestone's work order sets its snapshot version.
- **The javadoc jar is 4.4 MB**, against 113 KB for the main jar. Most of it is JDK 25's bundled
  javadoc fonts and scripts. It is harmless.
