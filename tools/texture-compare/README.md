# BC1–BC5 reference fixtures

## Reference builds

Use the M1 native arm64 bc7enc_rdo v1.08 executable, at commit `b9438627eef73a1157e84201b6fa6eb2ffd6d9f0`. The no-argument usage lists `-1`, `-3`, `-4`, `-5`, `-r` for rounded BC1/3 colour, `-f` for DX10 DDS, and `-b` to disable the black/transparent shortcut. D4 uses the defaults for search. Available settings include `-L0` through `-L18` for colour and `-hl`, `-h6`, `-h8` and `-hrN` for BC3–5 scalar search. [Pinned build transcript](../../docs/benchmarks/bc7-2026-12-06.md) · [Upstream usage](https://github.com/richgel999/bc7enc_rdo/blob/b9438627eef73a1157e84201b6fa6eb2ffd6d9f0/test.cpp#L18)

AMD's latest CLI release at verification was **V4.6.0**, commit `095a143ad8cfbf9ed5afa4ea63c735bfd0fd04dd`. Its Linux x86-64 tarball SHA-256 is `b5e6b9d30c7beceba2c4c18517fa89c087274443fdd33488eef068433422d093`. The release supplies Windows and Linux executables. On macOS arm64, configuring the unmodified tag with `cmake -S source -B native -DOPTION_ENABLE_ALL_APPS=OFF -DOPTION_BUILD_APPS_CMP_CLI=ON -DCMAKE_BUILD_TYPE=Release -DCMAKE_OSX_ARCHITECTURES=arm64` failed on the external GLM source tree and OpenCV. D4 used the official Linux binary in Docker on Ubuntu 22.04, platform `linux/amd64`. This is a quality-only reference. Its timing is unavailable. [Pinned AMD release](https://github.com/GPUOpen-Tools/compressonator/releases/tag/V4.6.0)

The CLI reports `version 4.6.0`. Its no-argument help lists `-fd BC1|BC2|BC3|BC4|BC4_S|BC5|BC5_S`, `-AlphaThreshold 1..255`, `-RefineSteps 1|2` for BC1 and `-CompressionSpeed` for the legacy formats. It describes `-Quality` as a BC7 option. D4 uses CPU defaults and also tests BC1 with threshold 128. To preserve the reference's stored component values, decode to an uncompressed DDS with `-fd ARGB_8888` or `-fd RGBA_8888_S`. The latter is the upstream format name for signed output. [AMD format names](https://github.com/GPUOpen-Tools/compressonator/blob/095a143ad8cfbf9ed5afa4ea63c735bfd0fd04dd/applications/_plugins/common/atiformats.cpp#L51)

## Reproduce

From the repository root, set `WORK` to a fresh absolute directory and `BC7ENC` to the pinned native executable. Unpack the verified AMD tarball in `WORK`. For the Docker fallback, use the following commands. Ubuntu's `libopenexr25` and its IlmBase dependency supply the two shared libraries missing from the base image. The image digest below was used for the measurements.

```sh
docker run --platform linux/amd64 --name texture-m2-reference -d \
  -v "$WORK:/work" -w /work \
  -e LD_LIBRARY_PATH=/work/compressonatorcli_linux_x86_64_4.6.0/pkglibs \
  ubuntu:22.04@sha256:b000e69a50ff940390233025e7a337fb8469b509e2334fa4d018ac30f3e18cdb sleep infinity
docker exec texture-m2-reference apt-get update
docker exec texture-m2-reference apt-get install -y --no-install-recommends libopenexr25
java tools/texture-compare/ReferenceFixtures.java "$WORK" "$BC7ENC" \
  docker exec texture-m2-reference /work/compressonatorcli_linux_x86_64_4.6.0/compressonatorcli-bin
docker rm -f texture-m2-reference
```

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
