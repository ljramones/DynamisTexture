# M1 chunk 2 review (Phases 1b, 2 and 3)

Status: Reviewed 2026-12-05 at `main` `a1c3981`. Verdict: **accepted with no required fixes.**
Chunk 3 (Phases 4 and 5) may start. [Work order](dynamistexture-m1-work-order.md) ·
[Chunk 1 review](dynamistexture-m1-chunk1-review.md)

## What was verified

| Claim | Evidence |
|---|---|
| PRs #3, #4 and #5 merged as `c737b63`, `78ff83b` and `a1c3981` | `gh pr list`; `git log origin/main` |
| CI green on each final PR commit (`b919321`, `7833ad1`, `d5610ad`) and each merge commit | Runs 47559548808, 47559993815, 47560944756, 47561196375, 47561863997 and 47561976354, all `success` |
| 751 tests, none skipped; Checkstyle steady at 35 | Local `mvn -B -ntp clean verify` at `a1c3981` with `DYNAMIS_TEXTURE_REQUIRE_KTX=true` |
| `ktx validate` really runs, in CI and locally | The CI log shows `Ktx2ValidationTest` with 32 run and 0 skipped. The test requires `ktx` v4.4.2, and checks exit code 0 and `"valid": true`. |
| The pinned KTX-Software `.deb` is genuine | Its SHA-256 matches the CI pin (`ca635ed4…3e027`), and its SHA-1 matches Khronos's published `.sha1` for the v4.4.2 asset |
| Chunk 1 items CR1–CR4 and CR6 | Code and tests reviewed: `PngColourTest.overrideToleratesUnreadableDeclarations…` and `ignoresMisplacedAndRepeatedColourDeclarations`, `PngDecoderTest.threeMiBStreamMatchesMappedPixels`, the 16384×16384 one-row bomb, and parameterized `PngSuiteTest`. No `createTempFile` remains in decoding. |
| CR5 | `Images.toWorking(Image, SegmentAllocator)`. Every returned level comes from the caller's allocator. |

## Code review

**Phase 1b.**
- Stream input grows a confined native buffer by doubling. The arithmetic always fits the incoming
  block, old arenas are closed, and the returned metadata holds plain values only, with no slices of
  the freed source.
- Colour chunks follow the new rules: the first in-place copy wins, misplaced copies are ignored, and
  with an override, content failures are tolerated while limits stay fatal.

**Phase 2.** The mip generator matches the Decisions table:
- the exact-footprint box uses integer arithmetic;
- the Kaiser kernel is centred on split integer and fractional parts, so translated kernels are
  bit-identical, which makes the `WRAP` shift test exact;
- mirrored repeat is correct;
- separable alpha weighting is done premultiplied;
- coverage bisection searches both endpoints and breaks ties toward the smaller scale;
- normals are renormalized at every level, including level 0.

Parallel rows write disjoint outputs, so results don't depend on thread count.

**Phase 3.**
- The writer's header, index and DFD fields match the KTX 2.0 and Khronos Data Format
  specifications, including the `LINEAR` qualifier on sRGB alpha. Key/value entries are sorted
  (unsigned) and padded. Levels are stored smallest first and aligned to 16 or 4.
- The reader bounds every offset and length before slicing. It enforces smallest-first order without
  overlap, rejects supercompression, and maps files without copying.
- `write(Path)` stages output in the destination directory and moves it into place atomically, which
  is the correct pattern.

## Noted, no action now

- **Kaiser near transparent edges.** A probe of a 32×1 transparent-to-opaque edge at `a1c3981` showed
  two effects:
  - Alpha rings to 2/255 and 253/255 next to the edge. That is inherent to sinc filters and is why
    `BOX` is the default.
  - Where filtered alpha clamps to 0, alpha-weighted colour stays within its neighbours' range, so
    nothing visible blows up.

  Revisit only if `KAISER` becomes a default for cut-outs.
- **Peak memory in parallel mip generation.** With parallelism above 1, the generator copies the base
  level into a shared arena and keeps every intermediate level until the chain is finished. At
  8192×8192 that is about 2.4× the float base level. Revisit in M4.
- **`Ktx2Reader` accepts `layerCount` 1 as a plain 2D texture,** which is consistent with the work
  order's "more than one layer" rule. If DynamisGPU needs to distinguish a one-layer array, expose
  `layerCount` on `Ktx2Texture` then.
- **`Ktx2Reader.read(Path, Arena)` has no overload that takes limits,** unlike the `ByteBuffer`
  entry point. Add one when the cooker first needs it.
- The Phase 3 **Merged** column says "See PR merge record". The Phase 4 PR sets it to `a1c3981`.
- KTX-Software 4.4.2 is installed locally at `~/.local/bin/ktx` (an approved black box).
