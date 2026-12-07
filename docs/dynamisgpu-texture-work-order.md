# Work order: the texture connector in DynamisGPU (GPU-1 and GPU-2)

Status: Issued 2026-12-07 by DynamisTexture's reviewer at the owner's request, for a new Codex session working
in DynamisGPU. It turns the [GPU-1/GPU-2 brief](dynamistexture-gpu-1-2-brief.md) into work items and replaces
the brief's timing.

| | |
|---|---|
| Repository | `ljramones/DynamisGPU` (local checkout `Layer2-Geometry-Animation/DynamisGPU`). Start from `origin/main`, which was `67b190e` on 2026-12-07. |
| Why now | The brief waited for DynamisGPU 2.0.0. The restructure has put Phase 16, and with it 2.0.0, on hold; `main` (2.0.0-SNAPSHOT, previews up to `v2.0.0-alpha.4`) is the base. DynamisTexture 0.2.0, which GPU-2 needs, was released on 2026-12-07. |
| Inputs | [The brief](dynamistexture-gpu-1-2-brief.md), the specification [`docs/mip-arithmetic.md` at `v0.2.0`](https://github.com/ljramones/DynamisTexture/blob/v0.2.0/docs/mip-arithmetic.md), and DynamisGPU's `AGENTS.md` and `docs/roadmap.md` ("Rules that hold throughout") |
| Reviewer | DynamisTexture's reviewer, through the owner. Report once per chunk. |

## Rules

1. **DynamisGPU's rules apply.**
   - Test every capability on native Metal, MoltenVK and lavapipe. Where a driver lacks a capability, refuse it with a clear error; never emulate silently.
   - Every kernel states an accuracy contract.
   - Performance claims are GPU time on named hardware.
   - Follow DynamisGPU's commit and documentation conventions.
2. **Other sessions are working in DynamisGPU.**
   - The restructure and MeshForge sessions, and their Codex sessions, change it now: the meshlet culling kernel (G3), the MeshForge connector, CI and the core modules. Don't disturb their work:
   - **You own:**
     - `dynamis-gpu-texture/**`;
     - `scripts/ci-dynamis-texture.sh`;
     - `docs/texture.md`;
     - files you add under `docs/benchmarks/`.
   - **Shared files** get small additive edits only:
     - the root `pom.xml`: one `<module>` line and one version property;
     - `.github/workflows/ci.yml`: install steps, and `dynamis-gpu-texture` in the lanes' `-pl` lists;
     - `scripts/build-slang-kernels.sh`: one block;
     - `scripts/check-adapter-dependencies.py`: one rule;
     - `ShaderBuildTest`: one entry;
     - the module tables in `AGENTS.md` and `README.md`, and one entry in `docs/roadmap.md`.
   - **Don't edit** `dynamis-gpu-api`, `-vulkan`, `-metal`, `-kernels`, `-shaders` (main code), `-test`, `-meshforge` or `-noise`. If the connector needs a change there, write the request (what, why, the smallest API) in your chunk report and continue with other items.
   - **Branches and PRs:**
     - Use branches `texture/*`.
     - Keep each PR to one item or a few.
     - Rebase on `origin/main` before opening and again before merging.
     - If an open PR from another session touches the same shared file, merge after it and rebase.
3. **Machine sharing.**
   - Take the machine-wide benchmark lock (`scripts/with-benchmark-lock.py`) for every timing run on the M4 Max.
   - The self-hosted `[macOS, ARM64, metal]` runner is shared, so don't queue redundant runs.
4. **No releases.** Don't change DynamisGPU's version, tag or publish anything. The connector ships in DynamisGPU's next release under the restructure plan.
5. **DynamisTexture comes only from its release bundle.**
   - Pin [0.2.0](https://github.com/ljramones/DynamisTexture/releases/tag/v0.2.0), zip SHA-256 `dc6c98df745ee841e0eef1e06d124298f272b77d9ff090692376513defee3630`.
   - Never copy its code.
   - If a public accessor a kernel needs is missing, report it and continue. DynamisTexture adds it in a patch release.
   - 0.2.1, which is coming, changes only BC1–BC3 encoders. Bump the pin in its own PR once it is published; conformance results must not change.
6. **Exactness is the contract.**
   - Every kernel here is integer-only, and its output is byte-identical to DynamisTexture's CPU output.
   - A mismatch is a defect in the kernel, the CPU code or the specification. Never answer one with a tolerance.
   - If the specification is ambiguous or disagrees with the CPU code, report the smallest input that shows it, then continue with other items. DynamisTexture fixes the specification and the CPU code together.
7. **No stops except the chunk 1 review.** A blocked item is reported in the chunk report. Work continues on the others.

## Chunks

| Chunk | Items | Stop |
|---|---|---|
| 1 | GT0–GT3 | Report and wait for review: wiring, harness and BC7 decode proven on three lanes. |
| 2 | GT4–GT11 | Report at the end. |

## Decisions (use these defaults)

| Topic | Default |
|---|---|
| Module | `dynamis-gpu-texture`, Java module `org.dynamisengine.gpu.texture`, package `org.dynamisengine.gpu.texture`. `requires transitive org.dynamisengine.gpu.api` and `org.dynamisengine.texture`. |
| Dependency | Property `dynamistexture.version` = `0.2.0` in the root POM. `scripts/ci-dynamis-texture.sh` follows `scripts/ci-meshforge.sh`: download, check the pinned digest, and run `install.sh` into `$MAVEN_REPOSITORY`. Run it in every CI job that builds the module. |
| Guardrail | `check-adapter-dependencies.py` lets only `dynamis-gpu-texture` depend on `org.dynamisengine:dynamis-texture`, plus `dynamis-gpu-bench` and `dynamis-gpu-test` if a benchmark or test needs it, as with MeshForge. |
| Kernels | Slang sources in `dynamis-gpu-texture/src/main/slang` with a `kernels.list`, and SPIR-V and MSL generated by `build-slang-kernels.sh` and committed. Kernel names must pass `check-kernel-ownership.py`. |
| Data | Compute pipelines bind buffers only. Texels and levels live in buffers in the CPU layouts: `RGBA32_Q24` levels as 16-byte texels, row-major, and blocks in KTX2 order. Your design choices (one buffer per level or offsets in one buffer, dispatch shapes) are recorded in `docs/texture.md`. |
| 64-bit integers | GPU-2 needs `GpuCapabilities.INT64`. On a device without it, GPU-2 refuses with a clear error, and the conformance test proves the refusal. GPU-1 uses 32-bit integers only. |
| Contracts | BC7 decode: `AccuracyContract(Order.FIXED, Bound.exact(), "BlockDecoder.decode")`. Mips: `"MipGenerator.generate"`. Quantization: `"Quantize.to8"` and `"Quantize.toCutoutRgba8"`. |
| API shape | Mirror `dynamis-gpu-noise`. `encode*` methods record work and leave results on the device (for GPU-3 and GPU-4 later). `generate`, `decode` and `quantize` methods read back into DynamisTexture's own types (`Image`, `MipChain`). |
| Test data | CI uses deterministic synthetic images, made in tests from fixed seeds, plus at most 1 MB of fixtures copied from DynamisTexture `v0.2.0`. Each copy is listed in a fixture README with its source path and SHA-256. The 12-image corpus is a local evidence run: prepared files must match the `sha256` column of [`tools/corpus/corpus.tsv`](https://github.com/ljramones/DynamisTexture/blob/v0.2.0/tools/corpus/corpus.tsv). On 2026-12-07 a matching set was at `/private/tmp/dynamis-bc7-linux/corpus/`. |

## Items

### GT0. Recheck the ground

- Recheck the brief's "DynamisGPU facts" table against `origin/main`, and record any changes in `docs/texture.md`:
  - the connector pattern;
  - the build wiring;
  - bindings;
  - `AccuracyContract`;
  - capabilities;
  - the lanes;
  - the test pattern;
  - benchmarks.
- Confirm that `INT64` is reported and that the existing `int64` conformance kernel passes on all three lanes. Record the result.

**Acceptance:** the table is in `docs/texture.md`, and the INT64 result is recorded per lane.

### GT1. Module and wiring

Do as the Decisions say:
- the module, `module-info`, POM and install script;
- the guardrail rule and the Slang build block;
- the `ShaderBuildTest` entry and the lanes' `-pl` lists.

**Acceptance:**
- CI is green on all jobs.
- A deliberate dependency on `dynamis-texture` from another module fails `check-adapter-dependencies.py`. Show it in the PR, then revert it.

### GT2. Conformance harness

An abstract `GpuTextureConformance` with Metal and Vulkan subclasses, gated by `compute.metal.required` and `compute.vulkan.required` as `GpuNoiseConformance` is. It must:
- fill output buffers with a sentinel, and check margins and padding stay untouched;
- compare whole outputs byte for byte, reporting the first mismatch with level, x, y, channel, GPU byte and CPU byte;
- print a one-line summary per test.

**Acceptance:** a test that plants a one-byte difference fails with that report on every lane.

### GT3. BC7 decode (GPU-1's proof kernel)

Decode BC7 UNORM and sRGB blocks to `RGBA8` on the device. The reference is `BlockDecoder.decode` from 0.2.0.

**Acceptance:** byte-identical on Metal, MoltenVK and lavapipe for:
- DynamisTexture's committed BC7 fixtures;
- 100,000 random blocks (seed 42), covering every mode, including the reserved one;
- images whose sizes leave partial edge blocks (1×1, 5×3, 13×7).

### GT4. Plan upload and input conversion

- Build the plan with `MipGenerator.plan(...)` and upload its integer tables: taps and weights per level, the sRGB tables and thresholds.
- Implement base conversion per the specification's "Conversion and quantization":
  - 8- and 16-bit codes;
  - binary32 by integer bit operations;
  - Q24 pass-through;
  - sRGB interpolation for wide sources;
  - luminance and RG expansion, and missing alpha;
  - normal renormalization at the base.

**Acceptance:** level 0 is byte-identical to `MipGenerator.baseLevel` for every source `PixelFormat` the CPU accepts, in both colour spaces, for normal and non-normal usage.

### GT5. Filtering and alpha weighting

- The horizontal then vertical passes, with 64-bit products and accumulators and arithmetic-shift rounding.
- Premultiply with P = (C × A + Q/2) >> 24, filter P, then unpremultiply with rounded division and the specification's sign and zero rules.
- Clamp at the output.
- The next level reads the raw level before coverage correction.

**Acceptance:** every level is byte-identical to `MipGenerator.generate` for:
- BOX and KAISER, with CLAMP, WRAP and MIRROR;
- alpha weighting on and off;
- sizes 1×1, 1×N, N×1, 13×7, 257×129, 256² and 1024².

### GT6. Normals and coverage

- **Normal renormalization:**
  - an exact floor integer square root of the shifted 64-bit radicand;
  - rounded component division;
  - the zero-length fallback.
  - The CPU uses a 32-step bit loop. Any exact method is acceptable (a float or table guess with integer correction, for example); test it exhaustively near perfect squares.
- **Coverage:**
  - integer counts by a fixed-order reduction or integer atomics;
  - the specification's two initial probes, its 24 bisection steps and its exact tie rules;
  - the base coverage, computed once.

**Acceptance:**
- Byte-identical to the CPU on normal maps (including zero-length and near-zero vectors) and on cut-outs at thresholds 0, 0.25, 0.5, 0.75 and 1, at every level.
- The square root matches a 64-bit reference on every perfect square k² and k² ± 1 across the radicand range, by sampling plus the edges.

### GT7. Quantization

The quantization targets are:
- `RGBA8` sRGB and linear, via the plan's threshold table;
- `R8`, `RG8`, `R8_SNORM` and `RG8_SNORM`;
- the cut-out `RGBA8` with its binary alpha threshold.

**Acceptance:** byte-identical to `Quantize.to8` and `Quantize.toCutoutRgba8` for every target, at every level of GT5's and GT6's cases.

### GT8. API and contracts

Public `encode*` (results stay on the device) and read-back methods, with the contracts from the Decisions.
- Refuse unsupported inputs with the same exception types and messages as the CPU where they overlap:
  - signed sources;
  - HDR, which is reserved for M3;
  - devices without INT64.
- Javadoc on every public type.

**Acceptance:**
- Read-back results equal the CPU's `MipChain` and `Image` objects byte for byte.
- `encode*` results read back afterwards are identical too.

### GT9. Conformance matrix and corpus evidence

- **CI:** GT4–GT8's cases run on all three lanes.
- **Local evidence:** the 12-image corpus. Cover each image's usage from `corpus.tsv`, every level, both filters, and every quantization target that applies.
- Record the counts (images, levels, bytes compared) and the result in `docs/benchmarks/texture-mips-<date>.md`.

**Acceptance:** zero mismatches on all three lanes.

### GT10. Speed (report only)

- **Measure** on the M4 Max under the lock, at 4096² and 8192² synthetic RGBA8 sRGB sources, BOX and KAISER, alpha weighting on:
  - upload, compute and readback time, separately (GPU timestamps for compute);
  - compute as a fraction of the device's streaming-read bandwidth;
    - `GemmF16Conformance.decodeBandwidth` left the reactor with B20 (GT0), so measure the denominator in the same locked run: a kernel that streams at least 1 GiB from a buffer and writes a negligible result.
    - Use a public `dynamis-gpu-kernels` reduction, or a test-only read kernel in `dynamis-gpu-texture`.
    - Cite the historical figure in `docs/benchmarks-1.14.1.md` beside it;
  - DynamisTexture's own all-core CPU time on the same image.
- **Target:** at least 50% of streaming bandwidth for compute.
- **If it's missed:** say what limits it (64-bit multiplies, the square root, dispatch count, the coverage reductions) and what you tried. Don't stop. The reviewer decides.

**Acceptance:** the report is committed with medians (5 rounds of at least 20 ms after a warm-up, as DynamisGPU benchmarks do).

### GT11. Docs

`docs/texture.md` covers:
- what the connector does;
- the API;
- the contracts and the lane results;
- the data layouts;
- the refusal rules;
- links to the specification and the evidence.

Also add one row to the module tables in `AGENTS.md` and `README.md`, and one entry in `docs/roadmap.md`.

**Acceptance:** all links resolve, and the docs match the code.

## Report (once per chunk)

- **PRs:** each PR with its merge SHA, and the CI runs (PR and `main`) for all three lanes.
- **Per item:** the acceptance evidence.
- **Blocked items:** what is needed from whom.
- **Requests:** changes needed in restructure-owned modules or in DynamisTexture.
- **Proof of state:** `git status -sb` and `git log --oneline -3 origin/main`.

## Not in this work order

- GPU-3 (block encoding on the GPU) waits for DynamisTexture M9.
- GPU-4 (a device-resident cook pipeline) and GPU-5 (later paths).
- HDR mips (DynamisTexture M3).
- Decoding BC1–BC5 on the GPU. It is a small follow-up after GT3 if the owner wants it.
