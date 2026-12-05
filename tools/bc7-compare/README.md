# BC7 reference

Run `java tools/bc7-compare/Bc7Compare.java --build-reference`. The Java launcher checks out commit `b9438627eef73a1157e84201b6fa6eb2ffd6d9f0` and runs CMake and GNU Make in `~/.cache/dynamis-texture/bc7enc_rdo/<commit>/`. On Apple Silicon with ISPC, it builds `neon-i32x4/bc7enc` and `neon-i32x8/bc7enc`. Other ISPC hosts use `ispc/bc7enc`. `--cpp-only` or a missing ISPC executable selects `cpp/bc7enc`. CI consumes the small frozen conformance files. [Upstream source](https://github.com/richgel999/bc7enc_rdo/tree/b9438627eef73a1157e84201b6fa6eb2ffd6d9f0)

## Toolchains used

| | Apple M4 Max, macOS 27.0.1 arm64 | Ubuntu 24.04 x86-64, Docker Desktop on M4 Max |
|---|---|---|
| JDK | Temurin 25.0.4+7 | Temurin 25.0.5.1+2 |
| Git | 2.56.1 | 2.43.0 |
| CMake / GNU Make | 4.5.1 / 3.81 | 3.28.3 / 4.3 |
| Compiler | Homebrew Clang and libomp 23.1.7 | GCC/G++ 13.3.0, OpenMP |
| ISPC | 1.32.0, LLVM 23.1.3 | 1.17.0, LLVM 12.0.1 |
| Encoders built | both NEON widths and bc7enc.cpp | bc7e.ispc and bc7enc.cpp |

The pinned CMake project requests SSE2, SSE4, AVX and AVX2. Mac arm64 ISPC rejected the x86-64 architecture. The historical fixtures came from the Linux build. For native arm64, the Java launcher invokes ISPC outside the source tree with `--arch=aarch64 --target=neon-i32x4` or `neon-i32x8`, `-O2 --opt=fast-math --opt=disable-assertions`. CMake builds its usual C++ target with `SUPPORT_BC7E=1`, the corresponding generated header, and the matching object on the link line. `make VERBOSE=1` prints every compile and link invocation. The locked highest-level corpus run selects the faster width by total encoder-reported time. Set `CC=/opt/homebrew/opt/llvm/bin/clang`, `CXX=/opt/homebrew/opt/llvm/bin/clang++`, `CPPFLAGS=-I/opt/homebrew/opt/libomp/include` and `LDFLAGS=-L/opt/homebrew/opt/libomp/lib` on the Mac. On Linux, the launcher supplies GCC's standard `cstdint` include and links the pinned ISPC objects with `-no-pie`. Both builds use unmodified upstream source.

## Options verified with the pinned executable

Run the executable without arguments for its usage text. Use `bc7enc -U -u6 input.png result.dds decoded.png` for highest-quality ISPC. `-u0` through `-u6` cover its seven levels. Use `-C -u0` through `-C -u4` for the five C++ levels. Both use stored-code RGB/RGBA error by default. Omit `-s` (ISPC perceptual weights), `-e` (C++ reduced entropy) and `-z` (rate-distortion optimization). BC7 is the default format. The last two positional arguments name the DX10 DDS and unpacked RGB PNG. Its `_alpha.png` companion stores the alpha channel. Keep both PNGs for verification.

Set `OMP_NUM_THREADS=1` for single-thread measurements and leave it unset for all cores. The usage's `-zt` controls RDO threading. The program reports `Total encoding time` independently of PNG and DDS I/O. Take M4 Max timings through the work order's machine-wide lock.

## Supplied comparison corpus

The [manifest](corpus.tsv) contains the exact original PNG URLs, their SHA-256 values, CC0 license, category, and the finished 2K input SHA-256. Save the source and optional opacity URLs under their original basenames in one directory. Run `java tools/bc7-compare/PrepareCorpus.java tools/bc7-compare/corpus.tsv SOURCES CORPUS`. This offline step verifies the original downloads, converts 16-bit samples by nearest rounding, expands grayscale to RGB, and combines the opacity maps. Cut-outs threshold alpha at 128, while smooth-alpha cases keep the original intermediate samples. Stored DEFLATE blocks keep the prepared PNG hashes independent of zlib version.

Use `mvn -B compile` before running the Java encoder and comparator with `-cp target/classes`. `NativeRuns.java`, `JavaRuns.java` and `Compare.java` verify all twelve prepared hashes and PNG headers before processing. Supply the input directory positionally or override it with `-Ddynamis.texture.corpus=DIR` on the Java command line. The [quality report](../../docs/benchmarks/bc7-2026-12-05.md) gives the commands and measured results for T-G1. The curve runner accepts `all` for native levels and `time` for Java. Run Mac timing commands with the unchanged DynamisGPU lock wrapper.
