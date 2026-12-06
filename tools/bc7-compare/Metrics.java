/** Per-image quality on the original stored byte codes. */
record Metrics(double rgbMse, double rgbPsnr, double alphaMse, double alphaPsnr,
    double ssim, double sourceCoverage, double decodedCoverage, double rgbaPsnr, long opaqueChanged,
    long binaryBlocksChanged, int maxError) {
  static Metrics measure(byte[] source, byte[] decoded, int width, int height) {
    long rgb = 0;
    long alpha = 0;
    long sourceCount = 0;
    long decodedCount = 0;
    long opaqueChanged = 0;
    int maxError = 0;
    int columns = Math.ceilDiv(width, 4);
    byte[] flags = new byte[columns * Math.ceilDiv(height, 4)];
    for (int i = 0; i < source.length; i += 4) {
      for (int c = 0; c < 3; c++) {
        int d = (source[i + c] & 255) - (decoded[i + c] & 255);
        rgb += d * d;
        maxError = Math.max(maxError, Math.abs(d));
      }
      int a = source[i + 3] & 255;
      int b = decoded[i + 3] & 255;
      int block = (i / 4 / width / 4) * columns + i / 4 % width / 4;
      if (a != b) {
        flags[block] |= 1;
        opaqueChanged += a == 255 ? 1 : 0;
      }
      if (a != 0 && a != 255) {
        flags[block] |= 2;
      }
      maxError = Math.max(maxError, Math.abs(a - b));
      alpha += (a - b) * (a - b);
      sourceCount += a >= 128 ? 1 : 0;
      decodedCount += b >= 128 ? 1 : 0;
    }
    double pixels = (long) width * height;
    double rgbMse = rgb / (3 * pixels);
    double alphaMse = alpha / pixels;
    double ssim = 0;
    for (int c = 0; c < 3; c++) {
      ssim += ssim(source, decoded, width, height, c);
    }
    long binaryChanged = 0;
    for (byte state : flags) {
      binaryChanged += state == 1 ? 1 : 0;
    }
    return new Metrics(rgbMse, psnr(rgbMse), alphaMse, psnr(alphaMse), ssim / 3,
        sourceCount / pixels, decodedCount / pixels, psnr((rgb + alpha) / (4 * pixels)),
        opaqueChanged, binaryChanged, maxError);
  }

  private static double psnr(double mse) {
    return 10 * StrictMath.log10(65025 / mse);
  }

  // All complete 11x11 Gaussian windows. Five first and second moments, computed separably.
  private static double ssim(byte[] a, byte[] b, int w, int h, int channel) {
    double[] weights = new double[11];
    double norm = 0;
    for (int i = 0; i < 11; i++) {
      weights[i] = StrictMath.exp(-((i - 5) * (i - 5)) / (2 * 1.5 * 1.5));
      norm += weights[i];
    }
    for (int i = 0; i < 11; i++) {
      weights[i] /= norm;
    }
    int columns = w - 10;
    double[][] ring = new double[11][columns * 5];
    double[] vertical = new double[columns * 5];
    double total = 0;
    for (int y = 0; y < h; y++) {
      double[] row = ring[y % 11];
      for (int x = 0; x < columns; x++) {
        double ma = 0, mb = 0, aa = 0, bb = 0, ab = 0;
        int at = (y * w + x) * 4 + channel;
        for (int j = 0; j < 11; j++) {
          double u = a[at + 4 * j] & 255;
          double v = b[at + 4 * j] & 255;
          double k = weights[j];
          ma += k * u;
          mb += k * v;
          aa += k * u * u;
          bb += k * v * v;
          ab += k * u * v;
        }
        row[x * 5] = ma;
        row[x * 5 + 1] = mb;
        row[x * 5 + 2] = aa;
        row[x * 5 + 3] = bb;
        row[x * 5 + 4] = ab;
      }
      if (y < 10) {
        continue;
      }
      java.util.Arrays.fill(vertical, 0);
      for (int j = 0; j < 11; j++) {
        double[] stripe = ring[(y - 10 + j) % 11];
        for (int i = 0; i < vertical.length; i++) {
          vertical[i] += stripe[i] * weights[j];
        }
      }
      for (int x = 0; x < columns; x++) {
        int p = x * 5;
        double ma = vertical[p], mb = vertical[p + 1];
        double va = Math.max(0, vertical[p + 2] - ma * ma);
        double vb = Math.max(0, vertical[p + 3] - mb * mb);
        double cov = vertical[p + 4] - ma * mb;
        double c1 = 2.55 * 2.55, c2 = 7.65 * 7.65;
        total += (2 * ma * mb + c1) * (2 * cov + c2)
            / ((ma * ma + mb * mb + c1) * (va + vb + c2));
      }
    }
    return total / ((long) columns * (h - 10));
  }
}
