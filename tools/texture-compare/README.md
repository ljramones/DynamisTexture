# Texture comparison tools

The M1 `tools/bc7-compare` commands remain reproducible at tag `v0.1.0`. Current `bc7` mode forwards to the original gate, build and timing drivers. The bounded idle wait and the source-launcher regression test apply at the new path. [BC7 commands and build](bc7.md)

## Inputs and commands

Run from the repository root with JDK 25 after `mvn -B compile`. The twelve prepared source PNGs are unchanged. The input generator verifies their SHA-256 values, produces per-format planes and checks each raw digest. BC4 uses data red, albedo green or source alpha. BC5 uses red and green. The reference PNGs carry unsigned samples, with green duplicated into red only when extracting a single green channel. [Source manifest](../corpus/corpus.tsv) · [Derived hashes](../corpus/format-inputs.tsv)

```sh
java -cp target/classes tools/texture-compare/TextureInputs.java "$CORPUS" "$WORK/inputs"
python3 ../DynamisGPU/scripts/with-benchmark-lock.py -- java -cp target/classes tools/texture-compare/TextureCompare.java BC4 encode "$CORPUS" "$WORK" BEST all
python3 ../DynamisGPU/scripts/with-benchmark-lock.py -- java -cp target/classes tools/texture-compare/TextureCompare.java BC4 determinism "$CORPUS" "$WORK" BEST all
python3 ../DynamisGPU/scripts/with-benchmark-lock.py -- java -Ddynamis.texture.image=rock -cp target/classes tools/texture-compare/TextureReferences.java "$WORK" BC4 rgbcx hr40 quality "$BC7ENC"
python3 ../DynamisGPU/scripts/with-benchmark-lock.py -- java -Ddynamis.texture.image=rock -cp target/classes tools/texture-compare/TextureReferences.java "$WORK" BC4 amd s0 quality docker exec texture-m2-reference /opt/amd/compressonatorcli-bin
java -cp target/classes tools/texture-compare/TextureReport.java BC4 "$CORPUS" "$WORK" java BEST quality "$WORK/bc4.csv"
java -cp target/classes tools/texture-compare/ScalarGate.java "$CORPUS" "$WORK" "$M1_RESULTS"
java -cp target/classes tools/texture-compare/ColourModels.java "$BC7ENC" "$WORK/model-check"
```

The format argument accepts BC1–BC5, BC4_S and BC5_S. Java qualities are FAST, BALANCED and BEST. Native colour settings are L0–L18. Scalar settings are hl, hr5, hr10, hr20 and hr40. The pinned parser clamps hr40 to 32. AMD speed levels s0/s1/s2 select normal (highest quality), fast and superfast. Supply the BC1 refinement count too, for example s0r2. For Docker mount `WORK` at `/work` and point the command at the pinned binary inside the container. [Fallback installation](#reproduce)

Use `bc7 compare`, `bc7 java`, `bc7 native` and `bc7 build` with the arguments of the corresponding M1 drivers. The determinism mode compares digests at 1, 2, 8 and all available processors. For timing and heavy corpus work, take the machine-wide lock for each foreground step. Check `uptime` before timing and retry outside the lock if load exceeds four. Report `lsof /tmp/dynamis-gpu-benchmark.lock` to the owner after 30 minutes of waiting. Choose `time` in the Java driver or replace `quality` with `one` or `all` in the native driver. Run native one before all for the matched per-image overhead. Java takes the middle of seven wall times after three warmups. Both drivers sample load before each measured step and abort after the configurable idle deadline. The report prints the median across images. BC2 and signed formats have Java-only timings. [Idle policy](bc7.md#options-verified-with-the-pinned-executable)

The CSV reports exact SSE scaled by 35² for scalar planes, decoded-code PSNR and SSIM, coverage and alpha changes where applicable, and reconstructed normal angular errors. BC1/BC3 also report RGB PSNR under the NVIDIA and AMD colour models. The model check compares all stored channels against the pinned tool's unpacked PNGs for each model. [G2 results and normal angles](../../docs/benchmarks/bc45-g2-2026-12-06.md)

For the colour gates, write one report per format and encoder to a common directory. Name the files `BC1-java-BEST.csv`, `BC1-rgbcx.csv` and `BC1-amd.csv`, and likewise for BC3. BC2 uses Java and AMD. Run `java tools/texture-compare/ColourGate.java REPORT_DIR` for the per-image gaps and gate verdict. [G1/G3 results and mode histograms](../../docs/benchmarks/bc123-2026-12-06.md)

## M2 milestone curves

Use a fresh work directory. Generate the verified reference PNGs with `TextureInputs.java CORPUS WORK/inputs`. Run Java FAST, BALANCED and BEST for every applicable format with `TextureCompare.java FORMAT time CORPUS WORK QUALITY one|all`. This retains the seven samples, their median and the common block payload. Completed timing records allow an interrupted campaign to resume. Use the same library build and corpus when resuming.

Run `TextureReferences.java WORK FORMAT rgbcx SETTING one|all BC7ENC` for BC1/BC3 L0–L18 and BC4/BC5 hl, hr5, hr10, hr20 and hr40. The AMD fallback supplies quality at s0, s1 and s2 for each format; for BC1 include both refinement levels, for example s0r1 and s0r2. Obtain PNGs and tool versions as described below.

Prefix each measurement with the DynamisGPU lock wrapper. After both worker counts finish, run these Java tools under the same lock, from the repository root:

```sh
python3 ../DynamisGPU/scripts/with-benchmark-lock.py -- java -cp target/classes \
  tools/texture-compare/TextureTimingPairs.java "$WORK" "$BC7ENC"
python3 ../DynamisGPU/scripts/with-benchmark-lock.py -- java -cp target/classes \
  tools/texture-compare/MilestoneCurves.java final "$CORPUS" "$WORK" "$REPORT.csv"
java tools/texture-compare/MilestoneGates.java "$REPORT.csv"
```

`MilestoneCurves` checks input digests and native one/all byte equality. BC1 cut-outs use RGB PSNR on source-opaque texels in all three decoder models. Coverage and binary-block changes are separate columns. The all-texel RGB score is retained as a labelled secondary measurement. A nonpositive native all-core estimate triggers six more paired measurements. The reported estimate is the median pair, with the raw process time, CPU time and matched overhead available for inspection. Missing AMD timings denote quality-only Docker runs.

## Reference builds

Use the M1 native arm64 bc7enc_rdo v1.08 executable, at commit `b9438627eef73a1157e84201b6fa6eb2ffd6d9f0`. The no-argument usage lists `-1`, `-3`, `-4`, `-5`, `-r` for rounded BC1/3 colour, `-f` for DX10 DDS, and `-b` to disable the black/transparent shortcut. D4 uses the defaults for search. Available settings include `-L0` through `-L18` for colour and `-hl`, `-h6`, `-h8` and `-hrN` for BC3–5 scalar search. [Pinned build transcript](../../docs/benchmarks/bc7-2026-12-06.md) · [Upstream usage](https://github.com/richgel999/bc7enc_rdo/blob/b9438627eef73a1157e84201b6fa6eb2ffd6d9f0/test.cpp#L18)

AMD's latest CLI release at verification was **V4.6.0**, commit `095a143ad8cfbf9ed5afa4ea63c735bfd0fd04dd`. Its Linux x86-64 tarball SHA-256 is `b5e6b9d30c7beceba2c4c18517fa89c087274443fdd33488eef068433422d093`. The release supplies Windows and Linux executables. On macOS arm64, configuring the unmodified tag with `cmake -S source -B native -DOPTION_ENABLE_ALL_APPS=OFF -DOPTION_BUILD_APPS_CMP_CLI=ON -DCMAKE_BUILD_TYPE=Release -DCMAKE_OSX_ARCHITECTURES=arm64` failed on the external GLM source tree and OpenCV. D4 used the official Linux binary in Docker on Ubuntu 22.04, platform `linux/amd64`. This is a quality-only reference. Its timing is unavailable. [Pinned AMD release](https://github.com/GPUOpen-Tools/compressonator/releases/tag/V4.6.0)

The CLI reports `version 4.6.0`. Its no-argument help lists `-fd BC1|BC2|BC3|BC4|BC4_S|BC5|BC5_S`, `-AlphaThreshold 1..255`, `-RefineSteps 1|2` for BC1 and `-CompressionSpeed` for the legacy formats. It describes `-Quality` as a BC7 option. D4 uses CPU defaults and also tests BC1 with threshold 128. To preserve the reference's stored component values, decode to an uncompressed DDS with `-fd ARGB_8888` or `-fd RGBA_8888_S`. The latter is the upstream format name for signed output. [AMD format names](https://github.com/GPUOpen-Tools/compressonator/blob/095a143ad8cfbf9ed5afa4ea63c735bfd0fd04dd/applications/_plugins/common/atiformats.cpp#L51)

## Reproduce

Use the pinned Linux executable and its libraries with an existing reference container, or start a new foreground `docker run --rm` for a single operation. The base image used here was `ubuntu:22.04@sha256:b000e69a50ff940390233025e7a337fb8469b509e2334fa4d018ac30f3e18cdb`, with `libopenexr25` and IlmBase installed. Prefix each heavy reference invocation with the shared lock wrapper. For historical BC1–BC5 fixtures, the command passed to `ReferenceFixtures` can include the wrapper before `docker exec`.

The Java launcher prints the exact commands, copies the three committed input crops and generates a 256-block solid-colour grid. Its `amd/` and `rgbcx/` outputs correspond to `src/test/resources/fixtures/bc/`. With a supported native AMD binary, give its absolute path as the third argument. Normal CI reads the committed reference outputs. [Fixture hashes and licences](../../src/test/resources/fixtures/README.md)

## Decoder conformance

Counts cover all four inputs. The difference is Java minus the reference in stored component codes. For signed formats both sides are signed bytes. Scalar counts include BC3 alpha and the active BC4/BC5 channels. Colour counts include BC1 and BC2 alpha when present. The signed DDS output is read through its declared channel masks. `ReferenceDecodeTest` reports each input separately.

| Reference | Output | Channels | −1 | 0 | +1 |
|---|---|---|---:|---:|---:|
| rgbcx | BC1 | colour / BC1–2 alpha | 0 | 114,688 | 0 |
| rgbcx | BC1-opaque | colour / BC1–2 alpha | 0 | 114,688 | 0 |
| rgbcx | BC3 | colour / BC1–2 alpha | 0 | 86,016 | 0 |
| rgbcx | BC3 | scalar | 0 | 28,361 | 311 |
| rgbcx | BC4 | scalar | 0 | 25,235 | 3,437 |
| rgbcx | BC5 | scalar | 0 | 50,390 | 6,954 |
| Compressonator | BC1 | colour / BC1–2 alpha | 0 | 104,604 | 10,084 |
| Compressonator | BC1-alpha | colour / BC1–2 alpha | 0 | 114,688 | 0 |
| Compressonator | BC2 | colour / BC1–2 alpha | 0 | 104,604 | 10,084 |
| Compressonator | BC3 | colour / BC1–2 alpha | 0 | 75,932 | 10,084 |
| Compressonator | BC3 | scalar | 0 | 28,672 | 0 |
| Compressonator | BC4 | scalar | 0 | 28,672 | 0 |
| Compressonator | BC5 | scalar | 0 | 57,344 | 0 |
| Compressonator | BC4_S | scalar | 2,960 | 25,712 | 0 |
| Compressonator | BC5_S | scalar | 7,676 | 49,668 | 0 |

rgbcx BC1 and BC3 colour matched exactly. Its scalar truncation accounts for the +1 differences. Compressonator's legacy four-colour decoder uses integer divisions such as `(2 * r0 + r1) / 3`, which can produce a colour code one below the rounded model. All signed scalar differences were within one. [AMD colour decoder](https://github.com/GPUOpen-Tools/compressonator/blob/095a143ad8cfbf9ed5afa4ea63c735bfd0fd04dd/cmp_compressonatorlib/dxtc/codec_dxtc_rgba.cpp#L490) · [Decoder contract](../../docs/bc-formats.md)

## M3 HDR inputs and references

Save the six unmodified 2K Radiance downloads under their manifest filenames. Run `java -cp target/classes tools/texture-compare/HdrCorpus.java CORPUS` to check each SHA-256, decode all 2048×1024 texels and reproduce this table. Each file is CC0. Luminance uses linear Rec.709 coefficients (0.2126, 0.7152, 0.0722), without exposure correction or solid-angle weighting. The median averages the middle two values. P1 uses sorted index floor((N−1)/100). [Download URLs and SHA-256](../corpus/corpus.tsv)

| Scene | Panorama | Peak | Median | P1 |
|---|---|---:|---:|---:|
| Direct sun | Kloofendal 48d Partly Cloudy | 73217.9456 | 0.190743359 | 0.0246089844 |
| Overcast | Overcast Soil | 5.27533125 | 0.0805036133 | 0.0165058838 |
| Window-lit interior | Brown Photostudio 02 | 110.827400 | 0.288060156 | 0.00872738037 |
| Night point lights | Shanghai Bund | 29373.5424 | 0.0371801758 | 0.00308342896 |
| Studio | Studio Small 09 | 543.412000 | 0.302729297 | 0.00374349365 |
| Sunset | Venice Sunset | 2670.51520 | 0.290429688 | 0.0125734497 |

`java -cp target/classes tools/texture-compare/FloatDds.java INPUT.hdr input.dds` writes DX10 R16G16B16A16_FLOAT (DXGI 10), saturating at ±65504. In the pinned 4.6.0 Linux container, run `compressonatorcli-bin -fd BC6H -Quality 1 input.dds unsigned.dds` or `-fd BC6H_SF` for signed. The CLI accepts quality from 0 to 1. Its short help mentions BC7 for quality and omits the signed BC6H spelling. Both invocations on the 128×128 crop succeeded and emitted DXGI 95 and 96 respectively. Decode either with `compressonatorcli-bin -fd ARGB_16F encoded.dds decoded.dds`. Both results held 131072 pixel bytes in the legacy DDS float layout (FourCC 113). [Pinned format names](https://github.com/GPUOpen-Tools/compressonator/blob/095a143ad8cfbf9ed5afa4ea63c735bfd0fd04dd/applications/_plugins/common/atiformats.cpp)

## BC6H conformance

Compile the Java tools into a temporary directory alongside the built library. The diagnostic palette and the library share a package and must use the same application class loader. Run from the repository root.

```sh
javac -cp target/classes -sourcepath tools/texture-compare -d "$CLASSES" tools/texture-compare/{HdrRuns,HdrDecoderGate,HdrReferences}.java
java -cp target/classes tools/texture-compare/HdrInputs.java "$CORPUS" "$WORK/inputs"
java -cp "target/classes:$CLASSES" HdrReferences "$WORK" "$CONTAINER" 1,0,0.25,0.5,0.75
java -cp "target/classes:$CLASSES" HdrRuns "$WORK" quality BEST all
java -cp "target/classes:$CLASSES" HdrDecoderGate "$WORK" "$CONTAINER" java '.*-BEST\.dds'
java -cp "target/classes:$CLASSES" HdrDecoderGate "$WORK" "$CONTAINER" amd '.*-q1\.dds'
java -cp "target/classes:$CLASSES" Bc6Conformance random "$WORK"
```

For each `random-{uf,sf}.dds`, decode with the same CLI's `-fd ARGB_16F` and run `Bc6Conformance input.dds decoded.dds`. The comparison checks every component against the Direct3D decoder and a replay of AMD's two documented differences. An unexplained sample fails the command. Both encoders' G7 metrics use the Direct3D reconstruction against identical saturated half-float sources. Signed input subtracts the median across the image's linear RGB samples before binary16 conversion.

### Shared host and cache

Start the HDR controllers outside the lock. Each cache miss takes the DynamisGPU wrapper for one foreground codec invocation. `lock-steps.tsv` records the UTC acquisition and worker exit, lock-owning PID, inherited descriptor and step identity. The controller releases the lock before queuing another image, sign, quality or decode. An encode key includes the SHA-256 of the complete source DDS, the binary digest, the DXGI sign and the exact binary32 quality. A decode key includes the compressed DDS digest and the output format. Entries under `~/.cache/dynamis-texture/reference/` contain the output and its SHA-256. The controller verifies the hash and extent on reuse. A digest conflict fails the step so the original evidence remains available.

For a timed corpus sweep, run `HdrRuns "$WORK" time BEST 1` for one worker or replace `1` with `all`. The controller records `uptime` outside each acquisition and rechecks after acquiring. When the one-minute load exceeds four, or a sampled outside process group uses more than 1.25 cores, it waits outside the lock and retries. After 30 minutes waiting it records `lsof /tmp/dynamis-gpu-benchmark.lock` in `lock-waits.log` for the owner. [Rule 17](../../docs/dynamistexture-m3-work-order.md#rules)
