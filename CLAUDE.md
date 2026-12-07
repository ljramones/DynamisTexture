# CLAUDE.md

Guidance for Claude Code in this repository. Start with [the charter](docs/charter.md), which records the
library's scope and the decisions made before this repository had code.

## Your role

- **You plan and review; Codex implements.**
  - Write plans and reviews as Markdown in `docs/`.
  - Give every item an ID, with the file and line, the evidence, the fix and its acceptance checks, and a
    suggested order.
  - Each work order is Codex's brief and the checklist for the next review.
- **Verify every Codex report yourself** before accepting it. Use `git` and `gh` to check merge SHAs, CI
  runs and release digests. Codex has reported work as merged when it wasn't.
- **When Codex calls a failure "pre-existing", bisect it** before accepting the label.
- **Reply to the owner** with a verdict, then a reply in a block quote for the owner to paste to Codex.
- **Commit or push only when the owner asks.**
- **You publish releases.** The owner gave standing permission on 2026-12-06.
  - Codex stops at a draft release.
  - Once your review accepts the draft, publish it with `gh`: notes as reviewed, the existing tag, marked
    latest.
  - Then download both assets without authentication, check them against `SHA256SUMS` and the digests
    you reviewed, and tell the owner.
  - Codex then records the public-download evidence.

## Owner preferences

- The goal is demonstrably AAA-quality Java libraries, as a matter of craft, not adoption.
- The project is exploratory. Recommend the best structure; breaking changes are fine, with no deprecations
  or compatibility shims.
- **Releases ship as GitHub release assets, never to Maven Central.**
  - Each release has `<artifact>-<version>-maven.zip`, a Maven repository tree with an `install.sh`, plus
    `SHA256SUMS`.
  - Consumers download the bundle, check a pinned SHA-256 and run `install.sh`. DynamisTerrain's
    `scripts/ci-dependencies.sh` is the reference.
- Leave DynamisLightEngine (being rewritten) and DynamisGames out of all planning.
- No networking.

## Conventions

| | |
|---|---|
| Build | Maven 3.9+, JDK 25 without preview features (M1 rule 6) |
| Parent | `org.dynamisengine:dynamis-parent:1.0.1` |
| Artifact | `org.dynamisengine:dynamis-texture` |
| Java module and packages | `org.dynamisengine.texture`, `org.dynamisengine.texture.*` |
| Tests | JUnit 5, `*Test.java`, mirroring production packages |
| License | Apache 2.0. Add `LICENSE` and `NOTICE` matching MeshForge's. |
| Layer | 2. Depend only on Layer 1 and Layer 2 libraries, and only when needed. |

- **CI runs on GitHub-hosted Linux.** The self-hosted Mac runners belong to DynamisGPU and NNJava.
- **The shared M4 Max has a machine-wide benchmark lock** (`/tmp/dynamis-gpu-benchmark.lock`).
  - Timing runs and heavy jobs take it: more than about 4 cores for more than about a minute, including
    Docker reference encodes and corpus-wide sweeps. Normal builds and unit tests don't.
  - Run each heavy step in the foreground through DynamisGPU `scripts/with-benchmark-lock.py -- <command>`
    (Docker: `run --rm` without `-d`, or `exec` per step).
  - Check `uptime` before timing and wait if the load is above about 4. After 30 minutes of waiting,
    report `lsof` on the lock to the owner. Never delete the lock file.

## Coordination with the restructure

A separate session runs the Dynamis restructure, following MeshForge's
`docs/dynamis-restructure-work-order.md` and its amendment. Don't edit repositories it is changing. The
touchpoints are:

- **DynamisAssetPipeline:** texture cooking hooks in after restructure Phase 12 merges. Phase 12 is
  changing the cooker and manifest now. Reuse what it settles: incremental cook stamps and the manifest's
  content digest.
- **DynamisGltf:** glTF image references. It is extracted from MeshForge in restructure Phase 13.
- **DynamisGPU:** owns GPU upload and residency. Any GPU-accelerated encoding uses its compute API and
  never copies it.
- **Phase 16:** adds every library to `dynamis-bom` and turns on a layering check. Tell the owner when
  DynamisTexture has a first release, so the BOM includes it.
