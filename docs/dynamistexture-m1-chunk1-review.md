# M1 chunk 1 review (Phases 0 and 1)

Status: Reviewed 2026-12-05 at `main` `a2086d5`. Verdict: **accepted, with five items for Phase 1b**
before Phase 2 starts. [Work order](dynamistexture-m1-work-order.md)

## What was verified

| Claim | Evidence |
|---|---|
| PRs #1 and #2 merged as `47915f2` and `a2086d5` | `gh pr list`; `git log origin/main` |
| CI green on each final PR commit and each merge commit | Runs 47555822684, 47555905611, 47557881014 and 47558000160, all `success` |
| `main` is clean and in sync | `git status -sb` |
| 24 tests, 0 skipped, build succeeds, javadoc jar built with `failOnWarnings` | Local `mvn -B -ntp clean verify` at `a2086d5` |
| 162 valid and 14 corrupt PngSuite files; one ImageIO exception (`tbbn0g04.png`) | `PngSuiteTest`; the hand-derived expectation in `PngReference.expected` checks the 4-bit key against raw samples, per PNG Third Edition §11tRNS |
| Rule 10 proof and locked timing | PR #2 body |

## Code review

The decoder is correct on every point checked:
- chunk CRC and ordering;
- size arithmetic that cannot overflow;
- exact inflated length, and Adler-32 checked by a full pre-pass before pixel allocation;
- filter types and Paeth tie order;
- sub-byte sample unpacking;
- Adam7 pass geometry;
- `tRNS` keys compared on raw samples;
- the five ICC parametric curve types;
- `mluc` and `desc` bounds.

The guardrail tests (`RepositoryLanguageTest` and `ModuleBoundaryTest`) plant their violations in
`@TempDir`, as required.

A probe program, run against `a2086d5` from the test classpath, confirmed the findings below.

| Probe | DynamisTexture | ImageIO |
|---|---|---|
| A 142-byte PNG declaring 16384×16384 RGBA8 (1 GiB, inside default limits) with one row | `MALFORMED`, **0** pixel bytes requested | |
| `tRNS` on colour type 6 | `MALFORMED` | Error |
| `gAMA` after `IDAT` | `MALFORMED` ("late colour declaration") | Decodes |
| Corrupt `iCCP` with a `LINEAR` override | `MALFORMED` ("ICC header") | Decodes |

## Items for Phase 1b

Suggested order: CR1, CR2, CR3, CR4, CR6. CR5 moves to Phase 2.

### CR1. The override must skip colour resolution

- **Where:** `PngColour.java:100-104` reads and parses the ICC profile, and its description, even when
  an override is present. `IccProfile` constructor failures then fail the decode.
- **Evidence:** the probe's corrupt `iCCP` with a `LINEAR` override fails with "ICC header". The
  Decisions table says the override "forces the colour space and skips resolution".
- **Fix:**
  - With an override, colour chunk contents are interpreted best-effort only. Any failure to parse
    `iCCP` (stream or profile) or any other colour chunk leaves `declaredColorSpace()` empty, and
    `iccDescription()` empty where it is unreadable, instead of failing.
  - CRC, chunk structure and `maxMetadataBytes` checks stay fatal.
  - Compute the declaration eagerly and drop the lazy `Supplier` in `PngColour.Metadata`.
- **Acceptance:**
  - With an override, these decode, with `declaredColorSpace()` empty and the declared source still
    `ICC`:
    - an `iCCP` with an invalid zlib stream;
    - one with a bad ICC header;
    - one with an out-of-bounds tag.
  - Without an override, all three still fail with `MALFORMED`.
  - The existing override tests are unchanged.

### CR2. Misplaced or repeated colour chunks are ignored

- **Where:**
  - `PngDecoder.java:98-101` rejects colour chunks after `PLTE` or `IDAT`.
  - `PngColour.java:49,55,70,76,82` reject a second copy.
- **Evidence:**
  - The probe's late `gAMA` is rejected, while ImageIO decodes it.
  - libpng treats both cases as benign errors and ignores the chunk.
  - The pixels are intact in both cases.
- **Fix:**
  - Ignore `cICP`, `iCCP`, `sRGB`, `gAMA` or `cHRM` that appears after `PLTE` or `IDAT`, and any repeat
    of a chunk already seen. The first in-place copy wins.
  - Malformed **content** in an in-place colour chunk stays `MALFORMED` without an override, because
    the declared intent is then unknown.
  - Critical-chunk rules and `tRNS` rules are unchanged, because they affect pixels. ImageIO also
    rejects `tRNS` on colour type 6.
  - Record the policy in the Decisions table, using the row added below.
- **Acceptance:**
  - A `gAMA` after `IDAT` decodes as untagged `SRGB`.
  - Two `gAMA` chunks (1.0, then 0.45455) resolve to `LINEAR`.
  - An `sRGB` chunk after `PLTE` in an indexed image is ignored.
  - The mutation tests still pass.

### CR3. No temporary files in `decode(InputStream)`

- **Where:** `ImageDecoders.java:91-106` spools streams over 16 KiB to `Files.createTempFile` and maps
  that file.
- **Evidence:** a decoding library should not write to the file system. Doing so fails in read-only
  sandboxes, leaves source data on disk if the JVM is killed, and hard-codes a `.png` suffix for every
  format.
- **Fix:**
  - Read into native memory from a confined `Arena`. Grow by doubling, bounded by `maxSourceBytes`,
    and free the memory when decoding returns.
  - The trade-off is that a stream near the 1 GiB ceiling briefly needs up to twice its size in native
    memory. Texture sources are far smaller, and `Path` input still maps the file without copying.
- **Acceptance:**
  - `ImageDecoders` no longer references `Files.createTempFile`.
  - The existing stream tests (16384, 16385 and 34000 bytes, plus the ceiling) pass.
  - A new test decodes a 3 MiB stream and gets pixels identical to `Path` decoding.

### CR4. Lock in the declared-large bomb

- **Where:** `PngDecoderTest.java:96-129` covers images over the limit and excess inflation, but not
  an image **inside** the limits declared by a tiny file.
- **Evidence:** the probe shows the guarantee holds today (0 bytes requested), but no test protects
  it.
- **Fix:** add that case to the allocation-budget test.
- **Acceptance:**
  - A 16384×16384 RGBA8 `IHDR` with one compressed row fails with `MALFORMED`.
  - The counting allocator sees 0 bytes.
  - Thread heap allocation stays under 1 MiB plus the file size.

### CR5. `Images.toWorking` must take an allocator (Phase 2)

- **Where:** `Images.java:25` allocates with `Arena.ofAuto()`.
- **Evidence:** the Decisions table says segments come from the caller's `SegmentAllocator`.
- **Fix:** add a `SegmentAllocator` parameter. `MipSettings` or `MipGenerator.generate` passes the
  caller's allocator through. Do this as part of Phase 2's F1.

### CR6. Test granularity, from Phase 1b onwards

- **Where:** `PngSuiteTest.java:31-49` and `:54-68` loop over 162 files inside one test method, so the
  first failure hides the rest.
- **Fix:**
  - Convert these two loops to `@ParameterizedTest` with `@MethodSource`, one case per file.
  - From Phase 2 on, write one test method per acceptance check, and parameterize corpus tests by case.
- **Acceptance:** Surefire reports each PngSuite file as its own test.

Also fill in the Phase 1 **Merged** column of the work order's status table with `a2086d5`.

## Noted, no action now

- **The inflate pre-pass** (`PngPixels.java:57-75`) roughly doubles inflate work. It buys the guarantee
  that no pixel memory is allocated before the stream proves its length, which the bomb probe
  confirms. Revisit in M4 only if decode time matters.
- **The Phase 1 timing** decodes 162 PngSuite images averaging 1,300 pixels, so it mostly measures
  per-call overhead. Phase 5 re-measures decode on the 2048×2048 corpus.
- **Checkstyle** reports 35 warnings. That count is the baseline, and later phases should not raise it.
