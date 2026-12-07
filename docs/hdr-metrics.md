# HDR compression metrics

G7 compares BC6H encoders on the six 2048×1024 HDRIs in the corpus manifest. Both encoders receive the same linear RGB values stored as binary16. Decode both block streams with the Direct3D palette arithmetic and score all RGB channels equally. The implicit alpha of one has no weight. [Corpus manifest](../tools/corpus/corpus.tsv) · [BC6H decoder](bc-formats.md#bc6h-unsigned-and-signed-rgb)

## Source preparation

For UF16, clamp each channel to [0, 65504], then round to binary16, ties to even. For the signed diagnostic, sort all linear binary32 RGB samples of one image and subtract the median before clamping to [−65504, 65504]. For an even sample count, average the middle two in binary64 and round the median once to binary32. Count a texel once if any of its three channels is clamped. The two inputs for Kloofendal each contain two clamped texels. All remaining inputs contain zero. [Input preparation](../tools/texture-compare/HdrInputs.java)

## Exposure-averaged PSNR

For every integer exposure `c` from −10 through +10, map each channel value `v` to a display code.

```text
T(c, v) = round(min(255, 255 × (2^c × max(v, 0))^(1/2.2)))
```

Round a half-integer display value upward. Accumulate the squared difference between source and decoded display codes in a 64-bit integer. Divide by `21 × width × height × 3` to obtain MSE. The image score is `10 × log10(255² / MSE)` in dB. An exact reconstruction scores positive infinity.

## Log-RMSE

Compute `L(v) = log2(max(v, 2^-14))`. Report the square root of the mean squared difference between the source and decoded `L(v)`, averaged over all RGB samples. Zero is exact. Negative source and reconstructed samples map to the same low-radiance floor, so the signed series is diagnostic. [Metric implementation](../tools/texture-compare/HdrMetrics.java)

Against black, a one-pixel image with RGB (512, 0, 0) gives display red 186 at exposure −10 and 255 at the other 20 exposures. Its mPSNR is 4.869084156 dB and log-RMSE is 23/√3. For (1024, 0, 0), red saturates at all 21 exposures, giving 4.771212547 dB and 24/√3. Changing alpha does not change either score.

## Gates

For each unsigned image, the mPSNR gap is Compressonator quality 1 minus Java BEST. G7 allows at most 0.1 dB mean gap and 0.3 dB maximum gap. Java's mean log-RMSE must be at most the reference mean, and each image's ratio must be at most 1.05. The means give each of the six images equal weight. G8 separately compares binary16 component bits with the pinned external decoder and requires zero unexplained differences. [Gate implementation](../tools/texture-compare/HdrQualityGate.java) · [Reference differences](bc-formats.md#bc6h-unsigned-and-signed-rgb)
