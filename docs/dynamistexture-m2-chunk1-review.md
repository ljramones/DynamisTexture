# M2 chunk 1 review (Phase 1)

Status: Reviewed 2026-12-06 at `main` `b1b68ee`.

**Verdict:** Phase 1 is accepted. Chunk 2 (Phases 2 and 3) can start, with CR20 at the beginning of
Phase 2 and CR21 in Phase 3.

[Work order](dynamistexture-m2-work-order.md) · [Format specification](bc-formats.md) ·
[Reference conformance](../tools/texture-compare/README.md#decoder-conformance)

## What was verified

| Claim | Evidence |
|---|---|
| PR #11 merged as `b1b68ee` from head `68a15bf` | `gh pr view 11`: merged 2026-12-06T19:20:40Z |
| CI passed on the PR head and on `main` | Runs 47690555373 (PR, `68a15bf`) and 47690863007 (push, `b1b68ee`), both `success` |
| 1,076 tests, none skipped; Checkstyle 35; SpotBugs 0 | The reviewer's own `mvn -B -ntp clean verify` at `b1b68ee`, in a separate worktree, with `DYNAMIS_TEXTURE_REQUIRE_KTX=true`, under the benchmark lock |
| BC7 bytes and version 1 cook hashes unchanged (rule 14) | The diff from `202feef` changes no hash in `Bc7EncoderTest` or `CookGoldenTest` |
| The decoder follows the Decisions | **BC1:** `LegacyBlockDecoder` uses bit replication, the four-colour mode for `c0 > c1`, (2a + b + 1) / 3, the truncated three-colour midpoint, and alpha 0 at entry 3 only for `BC1_RGBA`. **BC2 and BC3:** colour is always four-colour. **BC4:** exact sevenths and fifths rounded half away from zero; −128 is treated as −127 after the mode comparison. |
| The descriptors are right | `Ktx2ValidationTest.descriptorMatchesKhronosCreate` compares each descriptor byte for byte with `ktx create --raw` for the same `VkFormat`, and checks the header's format value. This also proves the enum values. It caught one wrong sRGB value during the phase. |
| The reference comparisons pass | `ReferenceDecodeTest`: 4 inputs × (5 bc7enc_rdo + 8 Compressonator) = 52 cases. bc7enc_rdo, run with `-r`, matches BC1 colour exactly; scalar channels are within ±1. Compressonator is within ±1. |
| Hostile input | 100,000 seeded random blocks for each of the 14 compressed formats decode without exceptions. Wrong lengths, zero sizes and oversized dimensions throw `TextureFormatException`. |
| Fixtures stay in budget | 124 new files, 1.33 MB in total; the largest is 65,664 bytes. The limits were 2 MB and 200 KB. |
| The Compressonator fallback followed T1 | V4.6.0, the Linux tarball pinned by SHA-256, run in Docker. The native macOS arm64 build failed on its external GLM and OpenCV dependencies. Quality only; no timing. |

## Code review

- **The block API matches the Decisions.**
  - `BlockEncoder.vkFormat` covers the whole format table. `BlockApiTest` enumerates every combination
    of format, layout, transfer and policy.
  - Encoding any format other than BC7 throws `UnsupportedOperationException` until Phases 2 and 3.
- **The `BlockDriver` extraction kept BC7's bytes**, as the unchanged hashes show.
- **The bounded idle wait** (`68a15bf`) is outside Phase 1's items, but the owner requested it for the
  MeshForge showcase.
  - Before it, a timing driver waiting for an idle machine could hold the shared benchmark lock
    indefinitely. Now it gives up after 60 s and releases the lock.
  - Its test and the measured run under DynamisGPU's wrapper are in the PR.
  - Phase 2 deletes `tools/bc7-compare`, so the work order now asks T2 to keep this behaviour.
- **`CookSettings` still names its field `bc7Quality`**, now of type `BlockQuality`. Phase 5's C1 renames
  it, as planned.

## Items

### CR20. Make `BlockQuality` format-neutral

**Where.** `src/main/java/org/dynamisengine/texture/bc/BlockQuality.java:4–18`.

**Evidence.**
- The shared enum still carries BC7's search parameters (`partitions`, `iterations`).
- Its Javadoc describes BC7 ("Fit one ranked partition per mode…").
- Once BC4 and BC1 use it in Phases 2 and 3, that description becomes wrong for them.

**Fix.**
- Move the BC7 parameters into the BC7 search, for example as a package-private table keyed by quality.
- Rewrite the enum's Javadoc as a format-neutral search budget that points to `docs/bc-encoders.md`
  for each format's meaning.

**Acceptance.** BC7 hashes unchanged (rule 14); Javadoc builds without warnings. **When:** the first
commit of Phase 2.

### CR21. State each format's alpha behaviour in `AlphaPolicy`

**Where.** `src/main/java/org/dynamisengine/texture/bc/AlphaPolicy.java:5–8`.

**Evidence.** The Javadoc describes only BC7 ("BC7 may reconstruct alpha as 254 or 255").

**Fix.** When E3 and E4 land, document each format's behaviour under both policies, following the
Decisions row "Alpha policy by format".

**Acceptance.** The Javadoc matches the Decisions. **When:** Phase 3.

## Noted, no action now

- **The −128 comparison order for SNORM** (`docs/bc-formats.md`, "Scalar palettes") cites Direct3D's BC4S
  section. The reviewer did not check the specification's text independently. It matters only for
  foreign blocks whose endpoints are −127 and −128, in that order. Our encoder never writes −128.
- **G4 has no timed reference** for BC2 or the SNORM formats, because Compressonator ran only in Docker.
  The work order now says to report their times without a ratio, and to compare the others against
  bc7enc_rdo.
- **Status rows** should record the merge SHA, not a link to the merge event. The reviewer corrected
  row 1.
