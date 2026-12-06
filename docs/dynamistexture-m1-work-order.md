# Work order: DynamisTexture M1, PNG to BC7 KTX2

Status: Issued 2026-12-05. Amended the same day after the chunk 1 review (Phase 1b) and the
[chunk 3 review](dynamistexture-m1-chunk3-review.md) (the BC7 alpha policy, the like-for-like T-G1, and
items CR7–CR13 in Phase 5). Amended 2026-12-06 after the
[chunk 3 closeout review](dynamistexture-m1-chunk3-closeout-review.md) (CR16 and CR17 open Phase 6).

| | |
|---|---|
| Implementer | Codex |
| Reviewer | Claude, against this document, at each chunk stop |
| Inputs | [Charter](charter.md), [roadmap](dynamistexture-roadmap.md) (owner decisions O1–O3), `CLAUDE.md` |
| Starting point | `main` at `fec8ddc` (README only). `CLAUDE.md`, the charter, the roadmap and this file are untracked; Phase 0 commits them. |
| Repository | `github.com/ljramones/DynamisTexture` |
| Ends when | A PNG cooks into a KTX2 file with a full sRGB-correct mip chain and BC7 blocks, `ktx validate` passes, BC7 quality and speed are reported against bc7enc_rdo, and release 0.1.0 is drafted |

## Rules

1. **One phase, one pull request.** Branch from current `main`. Merge only after CI is green on the PR's
   final commit. Before starting a phase, check that CI passed on the current `main` commit.
   - **Phase 0 exception (approved 2026-12-05).** Phase 0 starts from `fec8ddc`, which has no CI because
     Phase 0 creates the first workflow. Record this in the Phase 0 PR.
   - Phase 1 starts only after the Phase 0 merge commit's own CI run on `main` passes.
2. **Reference first.**
   - Every acceptance check compares the code against something outside it: a specification, an
     external decoder or validator, or an analytic property.
   - A test that compares the library only with itself counts only for round trips and determinism.
   - Land each phase's fixtures and reference tests in the same PR as its code. If a reference test
     caught a bug during the phase, say so in the PR.
3. **Stay in scope.** Build only the items listed for the phase. If you find a problem outside the
   phase, list it in the PR as a finding and leave it.
4. **Use the defaults in "Decisions".** If you must deviate, say so in the PR and explain why.
5. **Java only (owner decision O3).**
   - Everything you write in this repository is Java: the library, tests, fixture generators, comparison
     tools and the release packager.
   - Tools are programs run with the `java` launcher. A multi-file source program is fine (JEP 458).
   - Do not add shell, Python, C or any other scripts. GitHub Actions YAML is accepted. So is the
     `install.sh` that the Phase 6 packager generates, because the owner's bundle format requires it.
   - External tools run strictly as black boxes:
     - KTX-Software 4.4.2 (`ktx`);
     - bc7enc_rdo at commit `b9438627eef73a1157e84201b6fa6eb2ffd6d9f0`, built with CMake;
     - DynamisGPU's `scripts/with-benchmark-lock.py`.
   - **If anything else non-Java seems necessary, stop and report.** The owner decides.
6. **No runtime dependencies.**
   - `module-info.java` requires only `java.base`.
   - Test scope allows JUnit 5 and AssertJ, with pinned versions.
   - Tests may use ImageIO (`java.desktop`) as an independent reference. ImageIO must never appear in
     `src/main`.
   - Do not compile with `--enable-preview` or add incubator modules.
7. **Determinism.**
   - Output bytes depend only on the input bytes, the settings and `COOK_VERSION`.
   - Output must be identical for every `parallelism` value, every run and every machine.
   - Use `StrictMath` for any transcendental function whose result reaches output bytes.
   - Run every floating-point reduction in a fixed order.
   - Never let output depend on hash iteration order.
8. **Hostile input.**
   - Every parser checks counts and lengths against the remaining bytes and the limits before it
     allocates.
   - Size arithmetic uses `long` or `Math.*Exact`.
   - Malformed input ends in a `TextureFormatException` that names the source. It must never cause
     another exception type, an `OutOfMemoryError` or a hang.
   - Each parser gets a seeded (seed 42) structured-mutation fuzz test of at least 10,000 cases:
     - mutate chunk or field contents and recompute checksums, so mutations reach deep parsing;
     - truncate, reorder, duplicate and resize;
     - cap the whole test under 60 s with `assertTimeoutPreemptively`.
9. **Keep docs true.**
   - Write real Javadoc on every exported type and member. Javadoc runs with `failOnWarnings`.
   - Update `README.md`, `docs/README.md` and the fixture README in the same PR as the change they
     describe.
10. **Prove the repository state.** At the end of every phase, the PR must include:
    - the merged PR URL;
    - the output of `git fetch && git status -sb` on `main`, showing a clean tree in sync with
      `origin/main`;
    - `git log --oneline -5 origin/main`;
    - the CI run URL for the merge commit;
    - the tail of `mvn -B clean verify`;
    - for each item ID, the test names that cover it.

    Do not report a phase as committed, merged or done unless that output shows it.
11. **Timing.** Every timing run on the shared M4 Max holds the machine-wide benchmark lock. Run it as
    `python3 <DynamisGPU>/scripts/with-benchmark-lock.py -- java …`, using DynamisGPU's existing
    wrapper unchanged. Quality numbers are deterministic and can be measured anywhere.

## Chunks and stops

| Chunk | Phases | Stop point |
|---|---|---|
| 1 | 0, 1 | Phase 1 merged. The reviewer checks the image model, PNG decoder and conventions before later phases copy them. |
| 2 | 1b, 2, 3 | Phase 3 merged. Phase 1b is the chunk 1 review fixes. |
| 3 | 4, 5 | Phase 5 merged, with the milestone report and the bc7enc_rdo comparison. Stop sooner if goal T-G1 fails (Phase 5). Phase 5 stopped once at T-G1, resumed with CR7–CR15, and merged at `8dbc836`. [Closeout review](dynamistexture-m1-chunk3-closeout-review.md) |
| 4 | 6 | Draft release ready. The owner publishes it, then you verify the public download. Phase 6 starts with CR16 and CR17 from the closeout review. |

Report once per chunk, listing every PR merged in it.

## Decisions (use these defaults)

| Topic | Default |
|---|---|
| Coordinates | `org.dynamisengine:dynamis-texture`, version `0.1.0-SNAPSHOT` until Phase 6. Java module `org.dynamisengine.texture`. |
| Parent | `org.dynamisengine:dynamis-parent:1.0.1` with an empty `<relativePath/>`. CI installs it from its GitHub bundle with SHA-256 `255cb2855ca4829ac965c10b99d61c046fd1b9b4b0f46ddaaade1c54ed761bff`; copy that step from MeshForge's `.github/workflows/verify.yml`. |
| Pixel storage | `java.lang.foreign.MemorySegment`. Rows are tightly packed unless an image states a larger row stride. 16-bit and 32-bit components are little-endian. Segments come from the `SegmentAllocator` in the options, and the default is `Arena.ofAuto()`. |
| Pixel formats (M1) | `R8_UNORM`, `RGB8_UNORM`, `RGBA8_UNORM`, `R16_UNORM`, `RGB16_UNORM`, `RGBA16_UNORM`, `RGBA32_SFLOAT` |
| Colour space | `ColorSpace.SRGB` or `ColorSpace.LINEAR`. Alpha is always linear, including in sRGB images. Alpha is straight (unassociated) everywhere. |
| Single-channel images | Luminance semantics: `R` expands to `(v, v, v, 1)`. |
| PNG output format | Gray at 1, 2, 4 or 8 bits → `R8`, scaling by `v × 255 / (2^d − 1)`. Gray at 16 bits → `R16`. RGB → `RGB8` or `RGB16`. Palette → `RGB8`, or `RGBA8` when `tRNS` is present. Gray with alpha → `RGBA8` or `RGBA16`, with gray replicated. RGBA → `RGBA8` or `RGBA16`. A `tRNS` colour key on gray or RGB gives the RGBA format of that bit depth; compare the key against raw samples before scaling. `sBIT` is ignored. |
| Colour chunk precedence | `cICP`, then `iCCP`, then `sRGB`, then `gAMA` (with `cHRM`). An image without any of them is `SRGB` (PNG Third Edition). |
| `cICP` | Primaries 1 (BT.709) with transfer 13 (sRGB) → `SRGB`. Primaries 1 with transfer 8 (linear) → `LINEAR`. Matrix coefficients must be 0 and the full-range flag 1. Anything else → `UNSUPPORTED`. |
| `iCCP` | Inflate the profile, bounded by `maxMetadataBytes`, and parse its header and tag table. Classify it as `SRGB` when `rXYZ`, `gXYZ` and `bXYZ` are each within 0.002 of the D50-adapted sRGB colorants and every tone curve (`curv` or `para`) is within 2/255 of the sRGB EOTF in linear light at all 256 codes. Classify it as `LINEAR` when the colorants match and the curves are the identity. Judge gray profiles by `kTRC` alone. Anything else → `UNSUPPORTED`. |
| `gAMA` and `cHRM` | `SRGB` when \|1/g − 2.2\| ≤ 0.05, and `LINEAR` when g = 1.0. Any other gamma → `UNSUPPORTED`. If `cHRM` is present, every chromaticity must be within 0.01 (xy) of BT.709 with a D65 white point, or the result is `UNSUPPORTED`. |
| Colour space override | `DecodeOptions.colorSpace(…)` forces the colour space and skips resolution. The metadata records both the declared value and that an override was applied. With an override, colour chunk contents are read best-effort only: a parse failure leaves the declared value empty and never fails the decode (review CR1). |
| Misplaced colour chunks | `cICP`, `iCCP`, `sRGB`, `gAMA` and `cHRM` chunks after `PLTE` or `IDAT`, and repeats of an earlier copy, are ignored, as libpng does. The first in-place copy wins. Malformed content in an in-place chunk is `MALFORMED` when there is no override (review CR2). |
| Decode limits | `maxWidth` and `maxHeight` 32,768. `maxPixels` 2^28. `maxDecodedBytes` 2 GiB. `maxMetadataBytes` 16 MiB. `maxSourceBytes` 1 GiB (applies to `InputStream` input). |
| Errors | `TextureFormatException extends IOException`, with `reason()` (`MALFORMED`, `UNSUPPORTED` or `LIMIT_EXCEEDED`), `source()` and `offset()` (−1 when unknown). Invalid settings throw `IllegalArgumentException` naming the setting. |
| sRGB transfer | The IEC 61966-2-1 piecewise curves, computed with `StrictMath`. 8-bit decode uses a 256-entry table built from the formula. Encoding is `q = floor(255 × oetf(clamp(v, 0, 1)) + 0.5)`. Linear UNORM8 encoding is `q = floor(255 × clamp(v, 0, 1) + 0.5)`. |
| Mip level sizes | `next = max(1, floor(previous / 2))` on each axis, down to 1×1. Each level is filtered from the previous level before any coverage scaling. |
| Filters | **`BOX` (default).** Output texel `i` covers source interval `[i·s, (i+1)·s)`, where `s = srcSize / dstSize`. Each source texel's weight is its overlap with that interval, normalized. **`KAISER`.** `h(x) = sinc(x / s) · w(x / (3s))`, where `w(t) = I0(4·√(1 − t²)) / I0(4)` for \|t\| ≤ 1 and 0 otherwise, and `sinc(u) = sin(πu) / (πu)`. `x` is the distance in source texels from the output texel's centre, mapped to `(i + 0.5)·s − 0.5`. Weights are normalized. Both filters are separable: horizontal pass first, then vertical. |
| Filter arithmetic | Accumulate in `double` in a fixed tap order and store as `float`. After filtering, clamp LDR levels to [0, 1], because `KAISER` rings. |
| Edge modes | `CLAMP` (default), `WRAP`, and `MIRROR`, which is mirrored repeat (−1 → 0, −2 → 1, as in Vulkan's `MIRRORED_REPEAT`). One mode applies to both axes. |
| Alpha-weighted colour | On by default for images with alpha. Premultiply colour by alpha, filter, then divide by the filtered alpha. Where the filtered alpha is 0, use the unweighted filtered colour. |
| Alpha coverage | Off by default. `COLOR_CUTOUT` turns it on with threshold 0.5. Coverage is the fraction of texels with α ≥ threshold. For each level, find a scale `s` in [0, 4] by 24 bisection steps, keeping the `s` whose coverage is closest to level 0's (ties go to the smaller `s`). Then set α′ = min(1, s·α). |
| Normal maps | Decode RGB as `n = 2v − 1`. Filter, then normalize. When \|n\| < 1e-12, use (0, 0, 1). Encode back as `v = (n + 1) / 2`. Filter alpha independently, without weighting. |
| Usage semantics | `COLOR` and `COLOR_CUTOUT` keep the decoded colour space. `NORMAL` and `DATA` treat stored values as data: the cooker relabels the image `LINEAR` without converting values, whatever the file declared, and never weights by alpha. |
| Parallelism | A `parallelism` setting, defaulting to `Runtime.availableProcessors()`. Work splits into fixed row or block ranges. Output never depends on the value, and the value is not part of the settings identity. |
| BC7 quality levels | `FAST`, `BALANCED` (default) and `BEST`. Javadoc and `docs/bc7-encoder.md` state what each level searches. |
| BC7 error metric | Sum of squared differences on 8-bit stored values, with equal weights for R, G and B. Alpha has weight 1 in blocks containing any alpha below 255. Opaque blocks exclude alpha from the error; what they must decode to follows the alpha policy. Texels outside the image (in partial edge blocks) have weight 0. |
| BC7 alpha policy | `Bc7Settings` carries `PRESERVE` or `NONE` (chunk 3 review CR7, roadmap TD8). **`PRESERVE`:** opaque blocks decode to alpha 255, and blocks whose alpha is only 0 and 255 keep it exactly. **`NONE`:** the image has no alpha. Every input alpha must be 255, alpha error is not counted, and every decoded alpha is 254 or 255. The cooker uses `NONE` when the decoded source has no alpha channel, and `PRESERVE` otherwise. |
| BC7 output format | `BC7_SRGB_BLOCK` for `SRGB` images, otherwise `BC7_UNORM_BLOCK`. Blocks are row-major, 16 bytes each, with bit 0 as the least significant bit of byte 0. |
| KTX2 scope (M1) | 2D textures with one layer and one face. Supercompression scheme 0. |
| KTX2 formats (M1) | `R8G8B8A8_UNORM` (37), `R8G8B8A8_SRGB` (43), `BC7_UNORM_BLOCK` (145), `BC7_SRGB_BLOCK` (146). `typeSize` is 1. |
| KTX2 layout | The level index lists level 0 first, while level data is stored smallest level first. Each level's offset is aligned to lcm(texel block bytes, 4), so 16 for BC7 and 4 for RGBA8, with zero padding. `uncompressedByteLength` equals `byteLength`. There is no supercompression global data. |
| KTX2 DFD | One basic descriptor block, exactly as the Khronos Data Format Specification defines for the VkFormat. In sRGB formats, the alpha sample carries the `LINEAR` qualifier. |
| KTX2 key/value data | `KTXwriter` only. Its value is `DynamisTexture cook <COOK_VERSION>` when the cooker writes the file, and `DynamisTexture` by default through the writer API. Entries are sorted by key bytes, as the specification requires. |
| `COOK_VERSION` | An `int` constant in `TextureCooker`. It is set to 1 in Phase 5 and bumps whenever cooked bytes change. |
| Fixtures | **Committed:** PngSuite, with its license text beside it; CC0 crops of at most 256×256 and 200 KB each; and images generated in tests. **Supplied:** the comparison corpus, through `-Ddynamis.texture.corpus=<dir>`, verified against SHA-256 values in `tools/bc7-compare/corpus.tsv`. |
| External tool installs | CI installs `KTX-Software-4.4.2-Linux-x86_64.deb` (or the `.tar.bz2`) from the v4.4.2 GitHub release, with a pinned SHA-256 that you compute once. Locally, install `KTX-Software-4.4.2-Darwin-arm64.pkg`. Tests run `ktx` through `ProcessBuilder`. They skip when it is missing, unless `DYNAMIS_TEXTURE_REQUIRE_KTX=true`; CI sets that variable. |

---

## Phase 0. Scaffold, CI and the image model

**S1. Build** (`pom.xml`)
- Use the coordinates and parent from Decisions, and `maven.compiler.release` 25 with `-Xlint:all`.
- Configure Surefire with `useModulePath=false`, as the root `CLAUDE.md` requires.
- Attach source and javadoc jars. Run Javadoc with `failOnWarnings` and doclint enabled.
- Set `project.build.outputTimestamp`, so the jars are reproducible.
- Add the enforcer rules: Java 25, Maven 3.9, dependency convergence, and banned runtime-scope
  dependencies.
- Checkstyle (`google_checks.xml`) reports and records its count. SpotBugs at maximum effort fails on
  high priority. JaCoCo reports.

**S2. Module.** `src/main/java/module-info.java` declares `org.dynamisengine.texture`. It exports each
public package as that package arrives.

**S3. Legal.** `LICENSE` holds the Apache 2.0 text, identical to MeshForge's. `NOTICE` matches
MeshForge's, with the project name changed.

**S4. CI** (`.github/workflows/verify.yml`)
- Run on `ubuntu-latest` with Temurin 25 and `permissions: contents: read`.
- Use a fresh Maven repository, as MeshForge's workflow does.
- Install the `dynamis-parent` bundle, then run `mvn -B -ntp clean verify`.
- Phase 3 adds the KTX-Software step.

**S5. Docs.**
- Commit `CLAUDE.md`, `AGENTS.md`, `docs/charter.md`, `docs/dynamistexture-roadmap.md` and this file.
- Update `AGENTS.md`:
  - point it to the roadmap and this work order;
  - replace "calls for Java preview features" with the rule 6 position: JDK 25, no `--enable-preview`;
  - add the O3 Java-only rule;
  - remove "documentation only".
- Add `docs/README.md`, indexing all of them.
- Update `README.md`: the status is now "M1 in progress", and it links the roadmap.
- Add `.gitignore` and `.gitattributes`. The latter marks `*.png`, `*.ktx2`, `*.dds` and `*.hdr` as
  binary.

**S6. Guardrail tests** (Java, in the normal suite)
- `ModuleBoundaryTest` reads `target/classes/module-info.class` with `ModuleDescriptor.read`. It asserts
  that the module requires only `java.base`. Because the main code compiles as a named module, this
  also keeps `java.desktop` (ImageIO and AWT) out of `src/main`.
- `RepositoryLanguageTest` walks the tracked tree, excluding `target/` and `.git/`. It fails on any file
  outside an allow-list:
  - `.java`, `.md`, `pom.xml`, and `.yml` under `.github/workflows/`;
  - `LICENSE`, `NOTICE`, `.gitignore` and `.gitattributes`;
  - any file under `src/test/resources/fixtures/` that the fixture README lists;
  - `tools/**/*.tsv` and `docs/benchmarks/*.csv`.

  This enforces O3 mechanically. Extending the list needs the owner's approval.

**I1. `ColorSpace` and `PixelFormat`** (`org.dynamisengine.texture.image`)
- `PixelFormat` exposes channels, bytes per channel, bytes per pixel, `hasAlpha()` and `isFloat()`.

**I2. `Image`**
- It holds width, height, format, colour space, row stride and a pixel `MemorySegment`, exposed
  read-only.
- The constructor validates that the stride is at least `width × bytesPerPixel` and that the segment
  covers every row.
- `withColorSpace(ColorSpace)` relabels the image and shares its pixels.

**I3. `TextureFormatException`, `DecodeLimits` and `DecodeOptions`**, as Decisions defines them.
`DecodeOptions` carries the limits, the optional colour space override and the allocator.

**I4. Colour maths** (`internal.color`)
- The sRGB EOTF and OETF, the 8-bit decode table and the quantizers from Decisions.
- `Images.toWorking(Image)` converts any M1 format to `RGBA32_SFLOAT` `LINEAR`. It applies the EOTF
  only to the colour channels of `SRGB` images, normalizes UNORM values, and expands single-channel
  images as Decisions says.

**Acceptance:**
- CI is green on the PR, and `mvn -B clean verify` passes locally.
- Both guardrail tests pass. Each also fails on a violation that the test plants in a `@TempDir`, so the
  repository never contains one.
- `srgbToLinear(0.5)` is 0.2140411 ± 1e-7, and `linearToSrgb8(0.5)` is 188.
- For all 256 codes, 8-bit sRGB → linear → 8-bit sRGB is the identity. The same holds for linear UNORM8.
- The decode table matches the direct formula exactly.
- `Image` rejects a short segment, a negative size and a stride below the minimum.

## Phase 1. PNG decoder

**P1. Container** (`internal.png`)
- Check the signature, then parse chunks, verifying the CRC-32 of every chunk.
- `IHDR` comes first and must use a valid bit depth and colour type combination from the
  specification's table. Compression and filter methods are 0. Interlace is 0 or 1.
- `PLTE` rules: required for colour type 3, forbidden for types 0 and 4, and ignored for types 2 and 6.
- `IDAT` chunks are consecutive, and `IEND` comes last. Ignore bytes after `IEND`.
- An unknown critical chunk is `UNSUPPORTED`. Skip unknown ancillary chunks.
- For APNG, decode the default image (`IDAT`) and ignore the animation chunks.

**P2. Decompression and filters**
- Inflate with `java.util.zip.Inflater` in zlib mode, so Adler-32 is checked. Stream across `IDAT`
  chunks without concatenating them.
- Inflated output is bounded by the exact expected size. Too few bytes or too many is `MALFORMED`.
- Apply filter types 0–4, with Paeth exactly as the specification defines it. Any other filter byte is
  `MALFORMED`.
- For Adam7, decode all seven passes. Skip empty passes, which have no filter bytes.

**P3. Pixels.** Output formats, scaling, palette and `tRNS` follow Decisions. 16-bit samples are
converted from PNG's big-endian order to little-endian.

**P4. Colour space.**
- Resolve the colour space by the rules in Decisions, including the `iCCP` profile parser.
- `ImageMetadata` records:
  - the declared colour space;
  - its source, one of `CICP`, `ICC`, `SRGB_CHUNK`, `GAMMA`, `UNTAGGED` or `OVERRIDE`;
  - the gamma, when present;
  - the ICC description, when present.

**P5. API** (`org.dynamisengine.texture.decode`)
- `ImageDecoders.decode(Path, DecodeOptions)`, `decode(ByteBuffer, String sourceName, DecodeOptions)`
  and `decode(InputStream, String sourceName, DecodeOptions)` each return
  `DecodedImage(Image, ImageMetadata)`.
- The decoder is chosen from the file signature. An unknown signature is `UNSUPPORTED`, and the message
  shows the first bytes in hexadecimal.

**P6. Fixtures**
- Commit PngSuite under `src/test/resources/fixtures/pngsuite/` with its license text, and record its
  source URL and version in the fixture README.
- Add a test-only PNG writer (`src/test/java/…/testing/PngChunkWriter.java`, using
  `java.util.zip.Deflater`) for hand-built cases.

**P7. Tests**
- **PngSuite valid files:** every file not starting with `x` decodes with a `LINEAR` override. Without an
  override, each either decodes or fails with `UNSUPPORTED` for colour resolution alone. The gamma-file
  bullet below lists those cases.
- **ImageIO cross-check:**
  - Decode each valid file with both decoders, using a `LINEAR` override so the gamma files decode too.
  - Expand both results to canonical RGBA16: gray replicated, palette and `tRNS` expanded, and every
    sample scaled by `v × 65535 / (2^d − 1)`.
  - The results must match exactly.
  - Where ImageIO departs from the PNG specification, list the file in the test with the specification
    section, and check it against a hand-derived expectation instead.
  - Record the SHA-256 of each canonical result in `pngsuite-expected.tsv` as a regression golden.
- **PngSuite corrupt files:** every `x*` file throws `TextureFormatException`.
- **Gamma files:** without an override, the `g*` files resolve to `SRGB` (g04, which is within 0.05),
  `LINEAR` (g10), or `UNSUPPORTED` (all others).
- **Colour chunks:** hand-built PNGs cover each `cICP` case, `sRGB`, `gAMA` with and without `cHRM`,
  untagged files, and precedence when several chunks are present.
- **ICC profiles:** the test generates its own profiles, which avoids license questions:
  - sRGB colorants with a `para` sRGB curve, and again with a 1024-entry `curv` table;
  - sRGB colorants with gamma 1.0;
  - Adobe RGB (1998) colorants with gamma 2.2, which must be `UNSUPPORTED`.

  Also commit one real-world sRGB profile from a CC0 source, and record it in the fixture README.
- **Limits and bombs:**
  - An `IHDR` over the limits fails with `LIMIT_EXCEEDED` before inflating.
  - An `IDAT` that inflates past the expected size stops one byte past it.
  - Pass a counting `SegmentAllocator`, and measure heap with
    `com.sun.management.ThreadMXBean#getThreadAllocatedBytes`. Both stay under 1 MiB plus the file size.
- **Fuzz:** follow rule 8, over at least 20 PngSuite files.
- **Report only:** decode MPix/s against ImageIO on the committed fixtures, as the median of 7 runs after
  3 warmups.

**Acceptance:** all of P7 passes, and the PR records the list of ImageIO exceptions, with the reason for
each.

## Phase 1b. Chunk 1 review fixes

Apply items CR1, CR2, CR3, CR4 and CR6 from the
[chunk 1 review](dynamistexture-m1-chunk1-review.md), in that order, in one PR. Each item there gives
its file, evidence, fix and acceptance checks.
- Commit the review document and this file's amendments in the same PR, and link the review from
  `docs/README.md`.
- Phase 2 starts after the Phase 1b merge commit's CI run on `main` passes.

## Phase 2. Mip generation

**F1.** `MipGenerator.generate(Image, MipSettings)` returns a `MipChain`: a list of `RGBA32_SFLOAT`
`LINEAR` levels. The source is converted with `Images.toWorking`, which takes a `SegmentAllocator`
(review CR5). The caller's allocator passes through to every level.

**F2.** Level sizes and chain length follow Decisions.

**F3.** The `BOX` and `KAISER` filters, with polyphase weights precomputed for each output row and
column. Follow the filter arithmetic in Decisions.

**F4.** The edge modes, including kernels wider than the whole level (use modular indexing).

**F5.** Alpha-weighted colour.

**F6.** Alpha coverage.

**F7.** Normal-map renormalization.

**F8.** `Quantize.toRgba8(MipChain, ColorSpace target)` encodes the colour channels with the sRGB OETF
or as linear UNORM, and the alpha as linear UNORM. The result is tagged with the target colour space.

`MipSettings` is a record holding:
- `filter` (`BOX`);
- `edgeMode` (`CLAMP`);
- `alphaWeighted` (automatic);
- `alphaCoverageThreshold` (an `OptionalDouble`, empty by default);
- `normalMap` (false);
- `parallelism`.

**Acceptance:**
- **Level sizes:** 1×1 gives one level, 1×1000 gives ten, 255×129 gives eight and 4096×4096 gives
  thirteen, each with the exact sizes per level.
- **Mean preservation:** `BOX` preserves each channel's mean in linear light at every level, within
  1e-6 relative. Test every size from 1×1 to 17×17, plus 255×129 and 1×1000.
- **sRGB correctness:** a 2×2 checker of sRGB 0 and 255 gives a level-1 value of linear 0.5, which
  encodes to sRGB 188, not 128.
- **Alpha weighting:** a transparent red texel next to opaque green texels does not tint level 1. Its
  colour stays exactly green.
- **Coverage:** on a committed CC0 alpha-tested crop with coverage enabled, every level i satisfies
  \|coverage_i − coverage_0\| ≤ max(0.01, 1/N_i), where N_i is the level's texel count. The PR
  reports the same numbers with coverage disabled, to show the drop.
- **Normals:**
  - Every texel of every float level has unit length within 1e-5.
  - After `toRgba8` decoding, every length is within 0.014 of 1.
  - Neighbouring normals (1,0,0) and (−1,0,0) give (0,0,1).
- **Edge modes:**
  - With `WRAP` on power-of-two sizes, generating mips commutes with circular shifts:
    `mip(shift(img, 2^k·t))` equals `shift(mip(img), t)` bit for bit at level k.
  - With `MIRROR`, a left-right symmetric image stays symmetric at every level, within 1e-6. Mirrored
    texels sum their taps in the opposite order, so bit equality is not expected.
  - A constant image stays constant within 1e-7 under every filter and edge mode.
- **Frequency response.** Downsample horizontal sinusoids:
  - `BOX` has gain cos(πf) within 1e-3 at f = 0.1 and 0.375 cycles per source texel.
  - `KAISER` has gain of at least 0.9 at 0.2 cycles per destination texel, and at most 0.1 at 0.75
    cycles per destination texel.
- **Determinism:** `parallelism` 1 and 8 give bit-identical chains.

## Phase 3. KTX2

**K1. Writer.**
- `Ktx2Writer.write(Ktx2Texture, OutputStream)` and `write(Ktx2Texture, Path)`, implementing the scope,
  formats, layout, DFD and key/value data in Decisions.
- `Ktx2Texture` is a record holding the VkFormat, width, height, levels (`List<MemorySegment>`) and the
  key/value entries, copied defensively.

**K2. Reader.**
- `Ktx2Reader.read(Path, Arena)` maps the file and returns level slices without copying.
  `read(ByteBuffer, String sourceName)` is the second entry point.
- The reader accepts any VkFormat, exposing the raw value and the known enum constant when one exists.
- It validates:
  - the identifier and the index;
  - DFD and key/value bounds;
  - that levels lie inside the file, in order and without overlap;
  - the expected byte length of each level for known formats;
  - `levelCount` ≤ floor(log2(max(w, h))) + 1.
- Supercompression other than 0, more than one layer or face, and depth above 0 are `UNSUPPORTED`.

**K3. CI.**
- Install KTX-Software 4.4.2 as Decisions says, and set `DYNAMIS_TEXTURE_REQUIRE_KTX=true`.
- Tests write their KTX2 output under `target/ktx2/` and run
  `ktx validate --warnings-as-errors --format json` on each file. They assert exit code 0 and include
  the JSON output in any failure message.

**Acceptance:**
- **Validation:** `ktx validate` passes for all four formats at sizes 1×1, 1×7, 13×5 and 256×256, with
  full chains and with a single level. BC7 levels here can be any 16-byte blocks; Phase 4 supplies real
  ones.
- **Reading KTX-Software output:**
  - Produce a committed fixture with `ktx create` from a committed PNG: `R8G8B8A8_SRGB` with a generated
    mip chain. Record the exact command in the fixture README.
  - The reader reads it, with the expected level count and sizes. Level 0 equals the PNG's pixels.
- **Round trips:** writing and then reading gives identical levels and metadata. For our own files,
  `write(read(f))` is byte-identical to `f`.
- **Hostile files:** each of these fails with its own reason:
  - a level offset past the end of the file;
  - overlapping levels;
  - a huge `dfdByteLength`;
  - a key/value entry length that overflows;
  - too many levels;
  - a zero width;
  - supercompression scheme 1.

  The fuzz test follows rule 8.

## Phase 4. BC7

**B1. Decoder** (`org.dynamisengine.texture.bc`)
- `Bc7Decoder.decodeBlock` decodes one block, and `decode(blocks, width, height, ColorSpace)` returns an
  `RGBA8_UNORM` image.
- Implement every part of the format:
  - all eight modes;
  - the 2-subset and 3-subset partition tables and anchor indices;
  - the 2-, 3- and 4-bit interpolation weights, computed as `((64 − w)·e0 + w·e1 + 32) >> 6`;
  - p-bits, rotation and index selection.
- A block with no mode bit set decodes to (0, 0, 0, 0), as Direct3D's BC7 specification defines.
- References: the Khronos Data Format Specification (BC7 section) and Microsoft's BC7 format
  documentation.

**B2. Encoder.**
- `Bc7Encoder.encode(Image, Bc7Settings)` returns the blocks. The input must be `RGBA8_UNORM`, and the
  output format follows Decisions.
- Use all eight modes, every partition, rotation, index selection and p-bit option, so that `BEST` can
  reach every encoding the format allows.
- The quality levels differ in how much they search, not in which modes they allow. `BEST` fits every
  legal partition of every mode (chunk 3 review CR9); lower levels may rank partitions and fit a
  shortlist.
- Document the algorithm in `docs/bc7-encoder.md`:
  - endpoint estimation;
  - least-squares refinement;
  - partition pre-selection;
  - p-bit search;
  - what each level does.

**T1. Reference build** (`tools/bc7-compare/`, a Java program)
- A `--build-reference` subcommand runs `git`, `cmake` and `make` through `ProcessBuilder`. It builds
  bc7enc_rdo at the pinned commit with `-D SUPPORT_BC7E=TRUE` into
  `~/.cache/dynamis-texture/bc7enc_rdo/<commit>/`. That build includes both bc7e.ispc and
  bc7enc.cpp; the `-C` flag selects the latter at run time.
- If ISPC is not on the path, build without `SUPPORT_BC7E` and say so in every report.
- **On Apple arm64 (chunk 3 review CR11):** the pinned CMake asks ISPC for x86 targets only.
  - Compile the unmodified `bc7e.ispc` for `--arch=aarch64` with a NEON target, outside the source tree.
  - Build the C++ from the same sources and defines that the pinned CMake uses.
  - Record every command.

  This native build is the reference for quality and timing on the M4 Max.
- Read the option names (quality level, perceptual metrics, output files and threading) from the pinned
  build's usage text, and record them in the tool README. Don't rely on memory: the upstream README
  doesn't document every option.

**B3. Decoder conformance fixtures**
- Run the reference build on three committed CC0 crops (albedo, cut-out and normal map), and on a
  generated solid-colour grid image containing one solid 4×4 block per colour in the solid-colour test
  below.
- Commit its DDS output and its unpacked PNG (the encoder's own decoded result), and record them in the
  fixture README.
- Add a test-only DDS reader (DX10 header) to load them.

**Acceptance:**
- **Decoder:**
  - On the B3 fixtures, our decoder's output equals bc7enc_rdo's unpacked PNG for every texel.
  - Hand-built blocks for each mode decode to values derived from the specification. The test's comments
    show the derivation.
  - A block with no mode bit set decodes to zero.
- **Opaque guarantee (`PRESERVE`):** for every block whose source is fully opaque, every decoded alpha is
  255. This holds at every quality level, on the crops and on synthetic images.
- **Binary alpha (`PRESERVE`):** for every block whose source alpha is only 0 and 255, decoded alpha
  equals source alpha exactly, at every level.
- **No alpha (`NONE`):** every decoded alpha is 254 or 255 at every level, and an input with any alpha
  below 255 is rejected.
- **Solid colours:** on solid-colour blocks (a grid of 17 levels per channel × alpha {0, 128, 255}, plus
  all 256 grays), our maximum channel error at `BEST` is at most bc7enc_rdo's at its highest level, for
  every colour.
- **Partial blocks:** images of 1×1, 3×5, 5×3 and 6×6 encode and decode. Texels outside the image don't
  affect the encoding of texels inside it.
- **Mode coverage:** across the crops and synthetic set, `BEST` uses every mode at least once. The PR
  reports a mode histogram for each level.
- **Determinism:** `parallelism` 1 and 8 give bit-identical blocks.
- **Regression guards:** record each crop's PSNR at each level, and the SHA-256 of its blocks. A later
  PSNR more than 0.01 dB below the recorded value fails the test.

## Phase 5. Cooking, comparison and milestone report

**C1. Cook API** (`org.dynamisengine.texture.cook`)
- `TextureCooker.cook(DecodedImage, CookSettings)` returns a `Ktx2Texture`. `cookFile(Path in, Path out,
  CookSettings)` decodes, cooks and writes.
- `CookSettings` is a record holding:
  - `usage`: `COLOR`, `COLOR_CUTOUT`, `NORMAL` or `DATA`;
  - `format`: `BC7` (default) or `RGBA8`;
  - `bc7Quality`;
  - `filter` and `edgeMode`;
  - `alphaThreshold`;
  - `mipmaps` (true);
  - `parallelism`.
- In M1, every usage cooks to BC7 or RGBA8. M2 moves `NORMAL` to BC5 and single-channel `DATA` to BC4.
- `CookSettings.identity()` is a stable string covering every component except `parallelism`.
- `TextureCooker.COOK_VERSION = 1`.

**C2. Golden cooks**
- Use default settings on five inputs:
  - an albedo crop (`COLOR`);
  - a cut-out crop (`COLOR_CUTOUT`);
  - a normal-map crop (`NORMAL`);
  - a roughness crop (`DATA`);
  - a synthetic 13×7 RGBA gradient (`COLOR`, for odd sizes and partial blocks).
- `CookGoldenTest` records the SHA-256 of each output file beside `COOK_VERSION`.

**C3. End-to-end test.** Each golden is checked through the whole pipeline:
1. `ktx validate --warnings-as-errors` passes.
2. `Ktx2Reader` reads it back with the expected level sizes.
3. Each level is decoded with `Bc7Decoder`.
4. Its PSNR against the quantized `RGBA8` mip level must be at least the recorded value minus 0.01 dB.

**C4. Identity.**
- Changing any `CookSettings` component except `parallelism` changes `identity()`. The test enumerates
  the record's components by reflection, so a new component without identity coverage fails it.
- Changing `parallelism` changes neither the identity nor the output bytes.

**T2. Comparison** (`tools/bc7-compare/`, continued)
- **Corpus.**
  - `corpus.tsv` lists 12 CC0 images (Poly Haven or ambientCG), each a 2048×2048 8-bit PNG:
    - 4 opaque albedo textures (for example rock, wood, fabric and painted metal);
    - 2 alpha cut-outs;
    - 2 with smooth alpha;
    - 2 tangent-space normal maps;
    - 2 grayscale data maps.
  - For each image, record the URL, license, SHA-256 and category.
  - The tool reads the corpus from a directory and checks every SHA-256. It rejects anything that is
    not an 8-bit RGB or RGBA PNG. It downloads nothing; the README gives the links.
- **Runs.** Each run encodes the base level only. It covers:
  - every quality level the reference accepts, for bc7e.ispc and for bc7enc.cpp (`-C`), with no
    rate-distortion optimization (no `-z`);
  - our `FAST`, `BALANCED` and `BEST`.
- **Threads.** Time every encoder single-threaded and with all cores. For the reference, set
  `OMP_NUM_THREADS=1`, or leave it unset.
- **Decoding.** Decode every output with our decoder. First, check that our decoding of each reference
  output equals the reference's unpacked PNG. Any mismatch aborts the run.
- **Metrics.**
  - PSNR for RGB, and for A where the image has alpha. MSE is taken over 8-bit stored values, and
    PSNR = 10·log10(255² / MSE).
  - **The gate metric (chunk 3 review CR8)** matches what each encoder minimizes:
    - sources without alpha are scored by RGB PSNR, with ours under `NONE`;
    - sources with alpha are scored by RGBA PSNR (R, G, B and A weighted equally), with ours under
      `PRESERVE`.
  - **Alpha behaviour, for every encoder:**
    - opaque-source texels that don't decode to 255;
    - binary-alpha blocks whose alpha changed;
    - maximum per-texel RGBA error.
  - SSIM per RGB channel (11×11 Gaussian window, σ 1.5, K1 0.01, K2 0.03), averaged over the channels.
  - Coverage after BC7, for the cut-outs.
  - Corpus means of the per-image values.
- **Timing.**
  - Ours: encode only, in one JVM, as the median of 7 runs after 3 warmups.
  - Reference: its own reported encode time if it prints one. Otherwise, the process wall time,
    labelled as including PNG input and output.
  - Run on the M4 Max under the lock (rule 11), with the native arm64 bc7e.ispc build (T1, CR11). The
    Linux build supplies the committed B3 fixtures only. Timings from emulated x86 are not reported.
- **Output.** `docs/benchmarks/bc7-<date>.md` and a matching `.csv`. Each records the host, JDK,
  compiler, ISPC version, reference commit and exact command lines.

**Goals for T2**
- **T-G1 (quality).** On the gate metric, `BEST` trails bc7e.ispc at its highest level by:
  - at most 0.2 dB on the mean of the per-image gaps;
  - at most 0.5 dB on any single image.

  If the mean gap exceeds 0.5 dB or any image trails by more than 1.0 dB, **stop and report** the
  per-image table and mode histograms before Phase 5 merges. (Amended by the chunk 3 review. The first
  version compared RGB only, which credited the reference for alpha it doesn't keep.)
- **T-G2 (time).** `BEST` single-threaded takes at most 10× the reference's highest level, timed
  single-threaded on the same machine. Report it if it takes longer.
- **T-G3.** Report the quality and speed curve for every level of both encoders. The owner sets M4's
  speed targets from it.
- **Hard requirements on the full corpus:**
  - the alpha guarantees of each image's policy hold (`NONE` for sources without alpha, `PRESERVE`
    otherwise);
  - every reference block decodes bit-exactly.

**C5. Docs.**
- `README.md` gains a usage example that cooks a PNG.
- `docs/README.md` links the benchmark report and `docs/bc7-encoder.md`.
- The fixture README is complete.
- Add `docs/releases/unreleased.md`.

**Acceptance:** C2–C4 pass, T2's report is committed, and T-G1 and T-G2 are met or reported.

**Continuation after the T-G1 stop.**
- Apply CR7–CR13 from the [chunk 3 review](dynamistexture-m1-chunk3-review.md) on PR #7, in the order
  that review gives. Each item gives its file, evidence, fix and acceptance checks.
- Phase 5 merges when the amended T-G1 passes. That merge ends chunk 3.
- If T-G1 still fails after CR10, stop and report.

## Phase 6. Release 0.1.0 (draft)

**First:** CR17, then CR16, from the [chunk 3 closeout review](dynamistexture-m1-chunk3-closeout-review.md).
CR16 fixes what the cook goldens measure before version 1 of the cooked bytes ships.

**R1. Packager** (`tools/release/PackageRelease.java`)
- Build `dynamis-texture-<version>-maven.zip`: a Maven repository tree with the jar, pom, sources jar
  and javadoc jar, plus `install.sh`.
- `install.sh` has the same contract and text as the installer generated by MeshForge's
  `scripts/package-release.py`, with only the artifact list changed: `sh install.sh [maven args]`.
  Also write `SHA256SUMS`.
- The zip is deterministic:
  - entries are sorted;
  - timestamps come from `project.build.outputTimestamp`;
  - `install.sh` has mode 0755 and every other file 0644.

**R2. Release.**
- Set the version to 0.1.0. Create `docs/releases/0.1.0.md` from `unreleased.md`, then reset
  `unreleased.md`.
- Build the bundle twice. Paste both SHA-256 values into the PR; they must match.

**R3. Consumer smoke test** (`tools/release/consumer-smoke/`, a Java project)
- Start from a fresh `-Dmaven.repo.local`, seeded only from the `dynamis-parent` bundle and the new
  bundle.
- Compile a consumer that `requires org.dynamisengine.texture`.
- Run it on the module path: it cooks a committed PNG, then validates the result with `ktx validate`.

**R4. After merge.**
- Tag `v0.1.0` at the merge commit.
- Create a **draft** GitHub release, "DynamisTexture 0.1.0", with the notes, the zip and `SHA256SUMS`.
- **Stop.** The owner publishes the draft.
- After publication, download the public asset, verify its SHA-256 against `SHA256SUMS`, and report
  it. The owner then passes it to the restructure session for the Phase 16 BOM (roadmap X4).

## Not in this work order

- M2–M8 in the [roadmap](dynamistexture-roadmap.md): BC1–BC6H, HDR, speed, JPEG, EXR and ASTC.
- The X1–X3 integrations with DynamisAssetPipeline, DynamisGltf and DynamisGPU.
- Anything the charter says waits for the renderer rewrite.

## Status (Codex updates this table in each phase's pull request)

| Phase | Items | PR | Merged | Notes |
|---|---|---|---|---|
| 0 | S1–S6, I1–I4 | [#1](https://github.com/ljramones/DynamisTexture/pull/1) | `47915f2` | Rule 1 baseline exception applied. [Merge CI passed](https://github.com/ljramones/DynamisTexture/actions/runs/47555905611). |
| 1 | P1–P7 | [#2](https://github.com/ljramones/DynamisTexture/pull/2) | `a2086d5` | 162 valid PNGs, 14 corrupt PNGs, one ImageIO exception. PR records P7 timings and repository proof. |
| 1b | CR1–CR4, CR6 | [#3](https://github.com/ljramones/DynamisTexture/pull/3) | `c737b63` | PNG metadata recovery, native stream buffering and per-file conformance checks. |
| 2 | F1–F8, CR5 | [#4](https://github.com/ljramones/DynamisTexture/pull/4) | `78ff83b` | Linear mip chains, caller allocation, material filtering and quantization. |
| 3 | K1–K3 | [#5](https://github.com/ljramones/DynamisTexture/pull/5) | `a1c3981` | KTX2 reader, writer and required KTX-Software 4.4.2 verification. |
| 4 | B1–B3, T1 | [#6](https://github.com/ljramones/DynamisTexture/pull/6) | `12c3750` | Eight-mode BC7 and independent Linux ISPC fixtures. Mac uses the C++ fallback. |
| 5 | C1–C5, T2, CR7–CR15 | [#7](https://github.com/ljramones/DynamisTexture/pull/7) | `8dbc836` | Amended T-G1 passed at 0.180272 dB mean gap and 0.408150 dB worst (fern). T-G2 passed at 7.41×. [Native comparison](benchmarks/bc7-2026-12-06.md) · [First RGB-only stop](benchmarks/bc7-2026-12-05.md) · [Merge CI passed](https://github.com/ljramones/DynamisTexture/actions/runs/47675619903). |
| 6 | CR17, CR16, R1–R4 | [#9](https://github.com/ljramones/DynamisTexture/pull/9) | `fe268b8` | Cook version 1 hashes preserved. Two clean builds with Temurin 25.0.4+7 produced identical Maven bundles. Module-path consumer passed Khronos validation. On 2026-12-06, both [0.1.0 release assets](https://github.com/ljramones/DynamisTexture/releases/tag/v0.1.0) downloaded without authentication. The ZIP matched the downloaded `SHA256SUMS` and the reviewed SHA-256 `1836e6c2a8a2eaa8e77211e661198fbde79bd89c8e039572ec0dc03a517d22c7`. [CR19 verification](https://github.com/ljramones/DynamisTexture/pull/10) · [0.1.0 notes](releases/0.1.0.md). |
