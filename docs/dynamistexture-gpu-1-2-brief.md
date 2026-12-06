# Brief for DynamisGPU: the texture connector (GPU-1) and mip generation (GPU-2)

Status: Written 2026-12-06 by DynamisTexture's reviewer, as an input to DynamisGPU's own work order
(DynamisTexture roadmap M17). This is not a work order. The DynamisGPU session plans the work, sizes it
and runs it under its own rules.

| | |
|---|---|
| From | DynamisTexture, the engine's pure-Java texture library |
| For | The DynamisGPU session |
| Decisions | DynamisTexture O5 and TD7, quoted below |
| When | **GPU-1:** after the restructure releases DynamisGPU 2.0.0 (its Phase 16). The restructure is changing DynamisGPU now (B20), so nothing here starts before that. **GPU-2:** also after DynamisTexture 0.2.0, which ships the integer mip arithmetic GPU-2 reproduces. |
| Questions | Through the owner to DynamisTexture's reviewer |

## What DynamisTexture is

- A Layer 2 library: `org.dynamisengine:dynamis-texture`, Java module `org.dynamisengine.texture`.
  It requires only `java.base` and has no native code.
- It decodes PNG, generates mip chains in linear light, encodes BC7 (and BC1–BC5 from 0.2.0), and
  writes KTX2.
- Releases are GitHub release assets: a Maven bundle with `install.sh` and `SHA256SUMS`, never Maven
  Central. [0.1.0](https://github.com/ljramones/DynamisTexture/releases/tag/v0.1.0) is out; its zip's
  SHA-256 is `1836e6c2a8a2eaa8e77211e661198fbde79bd89c8e039572ec0dc03a517d22c7`. The restructure's
  Phase 16 adds it to `dynamis-bom`.
- Cooked bytes are a pure function of the input bytes, the settings and `COOK_VERSION`. They are
  identical for any thread count and on any machine.

## The contract

**O5:** GPU acceleration for texture work goes through DynamisGPU. It follows DynamisGPU's
conventions: a connector module, kernels built by `dynamis-gpu-shaders`, and native Metal and Vulkan
backends. There are no other GPU paths.

**TD7:**
- **Placement:** a `dynamis-gpu-texture` connector inside DynamisGPU, depending on `dynamis-gpu-api`
  and `dynamis-texture`. DynamisTexture never depends on DynamisGPU, so it stays complete on the CPU
  for headless tools and GitHub-hosted CI.
- **Exactness:** each kernel's output is byte-identical to DynamisTexture's CPU output at the same
  settings. In DynamisGPU's terms, that is `AccuracyContract` with `Order.FIXED`, `Bound.exact()` and the
  DynamisTexture method named as the reference. Cooks are then reproducible whichever device ran them.
- **A kernel that cannot be exact** gets its own settings identity, so its output never shares a cache
  entry with CPU output. It is limited to previews and runtime use.

**Where the CPU reference lives.**
- Unlike the noise connector, whose CPU twin `GpuNoiseReference` lives in DynamisGPU, the texture
  connector calls DynamisTexture itself as its reference. That avoids two copies drifting apart.
- If anything must be copied (a table generator, say), add a drift test in the manner of
  `NoiseSlangSourceTest`.

## DynamisGPU facts this brief relies on

A survey at DynamisGPU `d04bd5d` found the following. The restructure may change them, so recheck before
planning.

| Topic | Finding |
|---|---|
| Connector precedent | `dynamis-gpu-noise`: `KernelLibrary.load(...)`, then pipelines from `device.pipeline(...)`, parameter blocks and `encoder.dispatch(...)`. It offers `encode*` methods that keep results on the device and `fill*` methods that read back. Slang sources are listed in `kernels.list`; the generated SPIR-V and MSL are committed with their hashes. |
| Build wiring | A new module needs its own block in `scripts/build-slang-kernels.sh`, an entry in `ShaderBuildTest`, and a rule in `scripts/check-adapter-dependencies.py` saying only it may depend on `dynamis-texture`. |
| Compute bindings | Compute pipelines bind buffers only, and the image API is single-mip, so mip kernels read and write buffers. |
| Exactness | `AccuracyContract` (`api/compute/kit`); `docs/primitives.md:300` says GPU division is not correctly rounded; integer-only kernels (`Logic`, `Cast`) are exact "on every device, subnormals included". Noise is bit-exact only on Apple GPUs, because other drivers may fuse unmarked multiplies, so it stays off lavapipe. |
| Capabilities | `GpuCapabilities` has `INT64` and `ATOMIC_INT64` flags. |
| CI lanes | `ci.yml`: lavapipe on GitHub-hosted Linux; native Metal and MoltenVK on the self-hosted `[macOS, ARM64, metal]` runner. Each hardware module is added to the lanes' `-pl` lists. |
| Test pattern | An abstract conformance class with Metal and Vulkan subclasses gated by `compute.*.required`; sentinel-filled output buffers with untouched margins checked; bitwise comparison with the first mismatch reported. The mock backend runs only `vector_add`, so it covers argument checks only. |
| Benchmarks | The machine-wide lock `scripts/with-benchmark-lock.py`; opt-in benchmarks taking the median of 5 rounds of at least 20 ms after a warm-up; and no shared "% of memory bandwidth" utility (`GemmF16Conformance.decodeBandwidth` measures streaming-read GB/s). |

## GPU-1. Connector and conformance harness

1. **Module.** `dynamis-gpu-texture`, Java module `org.dynamisengine.gpu.texture`, which
   `requires transitive` `org.dynamisengine.gpu.api` and `org.dynamisengine.texture`.
   - Take `dynamis-texture` from its release bundle, with a pinned SHA-256 and `install.sh`, or from
     `dynamis-bom` once Phase 16 lists it. CI installs it the way it installs the other bundles.
   - Wire the module into the build scripts and guardrails listed above.
2. **Lanes.** Run on all three: Metal, MoltenVK and lavapipe. The kernels here use integer arithmetic
   only, which DynamisGPU already shows is exact on every device, so unlike noise they belong on
   lavapipe too. That gives an exactness check on GitHub-hosted CI.
3. **Harness.** A `GpuTextureConformance` base class, following the noise pattern:
   - Fill output buffers with a sentinel, and check that margins and padding stay untouched.
   - Compare the whole output byte for byte. Report the first mismatch with its level, x, y and channel,
     and the GPU and CPU bytes.
   - Print a summary after each test.
4. **The proof kernel is BC7 decoding.** Its reference is DynamisTexture's decoder: `Bc7Decoder.decode`
   in 0.1.0, and `BlockDecoder.decode` from 0.2.0.
   - BC7 decoding is integer-only by specification, so it is exact everywhere.
   - It also gives GPU-3 a device-side check for encoded blocks later.
   - Test it on the committed BC7 fixtures, on 100,000 random blocks (seed 42) and on partial edge
     blocks.

**GPU-1 acceptance:**
- The BC7 decode is byte-identical on all three lanes.
- A deliberately planted one-byte difference fails the harness with the report described above.
- The dependency guardrail rejects `dynamis-texture` in any other module.

## GPU-2. Mip generation

**Why GPU-2 waits for 0.2.0.** DynamisTexture 0.1.0 generates mips in `double`. Apple GPUs have no
double precision, and device division and square roots aren't exact, so no kernel can match 0.1.0 byte
for byte.
- DynamisTexture's M2 (BC-6, Phase 4 of its work order) moves LDR mip generation to integer fixed
  point, specified in `docs/mip-arithmetic.md`.
- Per-texel work then uses only integer add, subtract, multiply, shifts, comparisons, selects, and
  division by a positive integer with a stated rounding rule.
- Every value that needs floating point (filter weights, conversion tables and thresholds) is computed
  once on the CPU and handed over as integer tables in a public `MipPlan`.

**The work:**
- **Input.** Build the `MipPlan` with `MipGenerator.plan(...)` from DynamisTexture, upload it with the
  source image, and implement the specification's per-texel steps:
  - input conversion through the plan's tables;
  - the horizontal and vertical passes, clamping after the vertical pass;
  - alpha weighting;
  - coverage preservation (integer counting, by a fixed-order reduction or integer atomics, both exact);
  - normal renormalization (integer square root and rounded division);
  - quantization to `RGBA8`, `R8`, `RG8` and the SNORM targets through the plan's threshold tables.
- **64-bit integers are required throughout.**
  - Levels hold 24-bit fixed point in 32-bit containers.
  - Weights sum to 2²⁴, so every filter product, accumulator and division is 64-bit. This was settled in
    DynamisTexture's chunk 3 review, after 16-bit working values proved too coarse at low alpha.
  - Confirm `INT64` on all three lanes before writing kernels. If a lane lacks it, report it to
    DynamisTexture's reviewer through the owner.
  - Expect integer multiply-add to cost more than float on some GPUs. Mip generation is mostly limited by
    memory bandwidth, so measure before optimizing.
- **API.** Mirror the noise connector: one entry point keeps levels on the device for GPU-3 and GPU-4,
  and one reads them back.
- **Contract.** `AccuracyContract(Order.FIXED, Bound.exact(), "MipGenerator.generate")`.

**GPU-2 acceptance:**
- **Byte-identical on all three lanes,** at every level, for:
  - the twelve-image corpus, using the manifest at `tools/corpus/corpus.tsv` in DynamisTexture, whose
    CC0 sources are downloaded by hand and checked by hash;
  - DynamisTexture's committed crops;
  - edge cases: 1×1, 1×N and N×1, odd sizes, both filters with every edge mode, every usage, alpha
    weighting on and off, coverage thresholds, and normal maps.
- **Quantized levels** are byte-identical to DynamisTexture's `Quantize` for every target.
- **Speed,** on the M4 Max under the lock:
  - at least 50% of the device's measured streaming bandwidth for 4K and larger sources, using
    DynamisGPU's streaming-read measurement as the denominator;
  - the timing broken down into upload, compute and readback;
  - all-core CPU time from DynamisTexture reported beside it.

## What DynamisTexture supplies

- **The CPU reference,** in released bundles: 0.1.0 now, and 0.2.0 with `MipPlan` and
  `docs/mip-arithmetic.md`.
- **The corpus manifest,** with CC0 sources, URLs and SHA-256 values.
- **Settings identities.** Exact GPU output may share a cache entry with CPU output, because it is
  identical.
- **Answers on the specification.** If a kernel exposes an ambiguity, DynamisTexture fixes the
  specification and the CPU code together, and bumps `COOK_VERSION` if bytes change.

## Not in this brief

- **GPU-3,** block encoding on the GPU. It starts after DynamisTexture's M9 settles the encoders' error
  metric.
- **GPU-4,** a pipeline that stays on the device.
- **GPU-5,** later paths. Each gets its own brief.
- **HDR mips** (DynamisTexture M3) need floating point. Their GPU path will follow the noise precedent
  (exact where measured, Apple-only if need be) or TD7's separate-identity rule, and is decided then.
