# DynamisGPU texture connector: chunk 1 review (GT0–GT3)

Status: Reviewed 2026-12-07 at DynamisGPU `main` `a04969d`.

**Verdict:**
- **Chunk 1 is accepted.** BC7 decoding on the GPU is byte-identical to DynamisTexture 0.2.0 on native Metal, MoltenVK and lavapipe.
- **Chunk 2 (GT4–GT11) may start,** with one clarification to GT10, made in the work order: GT10 now measures its own bandwidth denominator.

[Work order](dynamisgpu-texture-work-order.md) · [Connector docs at `a04969d`](https://github.com/ljramones/DynamicGPU/blob/a04969d/docs/texture.md)

## What was verified

| Claim | Evidence |
|---|---|
| PR #27 merged as `a04969d` from head `094a311` | `gh pr view 27`: merged 2026-12-07T15:58:34Z. `origin/main` is `a04969d`. |
| CI passed all five jobs on the PR and on `main` | Runs 47859531923 (PR, `094a311`) and 47860629940 (push, `a04969d`). The jobs are the JDK 25 build, plus Apple GPU and lavapipe, each in fidelity and validation. All `success`. |
| The texture tests ran, not skipped, on every lane | In the `main` run's logs, the 4 tests ran with 0 skipped on: <ul><li>`MetalGpuTextureTest` on native Metal;</li><li>`VulkanGpuTextureTest` on MoltenVK and on lavapipe, in both modes.</li></ul> Each suite skips only the other backend's subclass. |
| GT0, INT64 | All three drivers report INT64, and `int64_arith` passes in both modes (baseline run 47685224824 on `67b190e`; the line `tier INT64: ran int64_arith` appears in the `main` run too). The ground-check table is in `docs/texture.md`. |
| GT1, wiring and pin | Shared files have additive hunks only:<ul><li>one module line and the `dynamistexture.version` property;</li><li>CI install steps and `-pl` entries;</li><li>one Slang build block, one `ShaderBuildTest` entry and one guard rule.</li></ul> No restructure-owned module changed. `ci-dynamis-texture.sh` pins 0.2.0 at `dc6c98df…defee3630`. The PR shows the guard's negative control: exit 1 naming the forbidden dependency, then exit 0 once restored. |
| GT2, harness | Every lane logs `planted level=3 x=1 y=1 channel=B GPU=0x01 CPU=0x00`. Sentinel margins and row padding are compared as part of every dispatch. |
| GT3, BC7 decode | Fixtures: 4,251,744 bytes compared. Random blocks, seed 42: 12,824,096 bytes, with mode counts 0–7 and reserved `[49971, 24973, 12485, 6241, 3217, 1550, 771, 412, 380]`. Edge sizes 1×1, 5×3 and 13×7 pass. The total, 17,078,104 bytes, matches the report. The read-back path also checks size, stride, format and colour space. |
| Fixture provenance | The four copied DDS files are byte-identical to DynamisTexture `v0.2.0`'s, 265 KB in all. |
| Contract | `GpuTexture.BC7_CONTRACT` = `AccuracyContract(…, Order.FIXED, Bound.exact(), "BlockDecoder.decode")`. |

## Clarification for chunk 2

- **GT10's denominator.** The brief named DynamisGPU's streaming-read measurement, which GT0 found absent: `GemmF16Conformance.decodeBandwidth` left with B20.
- **The change.** GT10 now measures the denominator in the same locked run, by streaming at least 1 GiB. The historical figure in `docs/benchmarks-1.14.1.md` is cited beside it.
