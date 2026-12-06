# BC7 reference

Run `java tools/texture-compare/Bc7Compare.java --build-reference`. The Java launcher checks out commit `b9438627eef73a1157e84201b6fa6eb2ffd6d9f0` and runs CMake and GNU Make in `~/.cache/dynamis-texture/bc7enc_rdo/<commit>/`. On Apple Silicon with ISPC, it builds `neon-i32x4/bc7enc` and `neon-i32x8/bc7enc`. Other ISPC hosts use `ispc/bc7enc`. `--cpp-only` or a missing ISPC executable selects `cpp/bc7enc`. CI consumes the small frozen conformance files. [Upstream source](https://github.com/richgel999/bc7enc_rdo/tree/b9438627eef73a1157e84201b6fa6eb2ffd6d9f0)

## Toolchains used

| | Apple M4 Max, macOS 27.0.1 arm64 | Ubuntu 24.04 x86-64, Docker Desktop on M4 Max |
|---|---|---|
| JDK | Temurin 25.0.4+7 | Temurin 25.0.5.1+2 |
| Git | 2.56.1 | 2.43.0 |
| CMake / GNU Make | 4.5.1 / 3.81 | 3.28.3 / 4.3 |
| Compiler | Homebrew Clang and libomp 23.1.7 | GCC/G++ 13.3.0, OpenMP |
| ISPC | 1.32.0, LLVM 23.1.3 | 1.17.0, LLVM 12.0.1 |
| Encoders built | both NEON widths and bc7enc.cpp | bc7e.ispc and bc7enc.cpp |

The pinned CMake project requests SSE2, SSE4, AVX and AVX2. Mac arm64 ISPC rejected the x86-64 architecture. The historical fixtures came from the Linux build. For native arm64, the Java launcher invokes ISPC outside the source tree with `--arch=aarch64 --target=neon-i32x4` or `neon-i32x8`, `-O2 --opt=fast-math --opt=disable-assertions`. CMake builds its usual C++ target with `SUPPORT_BC7E=1`, the corresponding generated header, and the matching object on the link line. `make VERBOSE=1` prints every compile and link invocation. The locked highest-level corpus run selects the faster width by the sum of estimated encode wall times. Set `CC=/opt/homebrew/opt/llvm/bin/clang`, `CXX=/opt/homebrew/opt/llvm/bin/clang++`, `CPPFLAGS=-I/opt/homebrew/opt/libomp/include` and `LDFLAGS=-L/opt/homebrew/opt/libomp/lib` on the Mac. On Linux, the launcher supplies GCC's standard `cstdint` include and links the pinned ISPC objects with `-no-pie`. Both builds use unmodified upstream source.

## Options verified with the pinned executable

Run the executable without arguments for its usage text. Use `bc7enc -U -u6 input.png result.dds decoded.png` for highest-quality ISPC. `-u0` through `-u6` cover its seven levels. Use `-C -u0` through `-C -u4` for the five C++ levels. Both use stored-code RGB/RGBA error by default. Omit `-s` (ISPC perceptual weights), `-e` (C++ reduced entropy) and `-z` (rate-distortion optimization). BC7 is the default format. The last two positional arguments name the DX10 DDS and unpacked RGB PNG. Its `_alpha.png` companion stores the alpha channel. Keep both PNGs for verification.

Set `OMP_NUM_THREADS=1` for single-thread measurements and leave it unset for all cores. The pinned driver's `Total encoding time` comes from C `clock()` and sums CPU time across threads. `NativeRuns` measures the whole process with `System.nanoTime()`. For each image, encoder and quality, subtract the one-thread encode CPU time from the one-thread process wall time to estimate its non-encode overhead. Subtract that overhead from each process wall time to estimate encode wall time. The CSV retains the process wall time, upstream CPU time and matched overhead. Java times only the BC7 call to `BlockEncoder.encode` with `System.nanoTime()`.

Hold the DynamisGPU lock throughout each timing run. Before a native process or a Java warmup/measurement group, the driver records the one-minute load average and total busy cores in `timing-load.csv`. On the M4 Max it also samples cumulative CPU time with the owner-approved read-only `/bin/ps -Ao pid=,pgid=,time=`. Over three seconds, it sums the CPU-time changes of processes in each outside process group. If any group exceeds 1.25 cores, it waits and resamples. Each row includes the busiest outside group's usage. Each timed step allows up to 60 seconds for an idle sample, including sampling and retry delays. Set `-Ddynamis.texture.idleTimeoutSeconds=N` on the Java command to choose a different positive limit. At expiry the driver records `timeout` in the CSV and exits with a failure before starting the encode. Process exit releases the shared lock. Rerun under the wrapper when the host is available.

## Supplied comparison corpus

The [manifest](../corpus/corpus.tsv) contains the exact original PNG URLs, their SHA-256 values, CC0 license, category, and the finished 2K input SHA-256. Save the source and optional opacity URLs under their original basenames in one directory. Run `java tools/texture-compare/PrepareCorpus.java tools/corpus/corpus.tsv SOURCES CORPUS`. This offline step verifies the original downloads, converts 16-bit samples by nearest rounding, expands grayscale to RGB, and combines the opacity maps. Cut-outs threshold alpha at 128, while smooth-alpha cases keep the original intermediate samples. Stored DEFLATE blocks keep the prepared PNG hashes independent of zlib version.

## Running the comparison

Compile with `mvn -B compile`. Each driver verifies the twelve input hashes and headers. Use `-Ddynamis.texture.corpus=DIR` to override the positional input directory. Prefix each Mac timing command with `python3 ../DynamisGPU/scripts/with-benchmark-lock.py --`. Use the same results directory for all steps of a comparison.

| Java source launcher | Arguments after the source file |
|---|---|
| `NativeRuns.java` | `manifest corpus results bc7enc ispc\|cpp highest\|lower\|all one\|all` |
| `JavaRuns.java` | `manifest corpus results gate\|best-time\|lower-time\|time one\|all [image]` |
| `ReferenceWidths.java` | `manifest corpus linux-results neon4-results neon8-results` |
| `Compare.java` | `manifest corpus results gate\|curve output.csv` |

Supply `-Xmx2g -cp target/classes` to the Java launcher for the last three programs. First run both NEON widths at ISPC's highest setting with both thread counts and use `ReferenceWidths` to check their independently unpacked pixels and their PSNR against Linux. Run the selected native binary at `highest all` and Java at `gate all`, then run `Compare gate`. It scores RGB on inputs without alpha and RGBA on inputs with alpha. Exit 0 passes both quality limits, 1 misses a target and 2 reaches the work order's stop condition.

For T-G2, run the selected reference at `ispc highest one` and Java at `best-time one`. For T-G3, fill the remaining measurements with ISPC `lower` and C++ `all` at both thread counts, Java `lower-time one` and Java `time all`. Run `RepeatTimings.java manifest corpus results bc7enc` with `-Xmx2g -cp target/classes` under the lock before the final `Compare curve`. If the first all-core estimate is nonpositive, it retains that observation and adds five paired single/all process measurements, alternating thread order. The curve uses the mean of all six matched estimates and flags any result below the overhead method’s resolution. It compares all four decoded channels of every native output against the reference PNGs and verifies the Java alpha policy. The CSV includes timings, per-image errors, coverage, SSIM and counts for all eight modes. [Exact commands and results](../../docs/benchmarks/bc7-2026-12-06.md)

To reproduce the pre-search fern diagnostic, use encoder revision `39b0a65`. Compile `FernOracle.java` with `javac -cp target/classes -sourcepath tools/bc7-compare -d target/oracle tools/texture-compare/FernOracle.java`. Run `java -Xmx2g -cp target/classes:target/oracle FernOracle manifest corpus neon4-results` against the highest-quality native fern output.
