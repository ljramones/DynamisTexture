package org.dynamisengine.texture.bc;

/** Fits one subset in signed, ordered binary16 code space. Reused across mode precisions. */
final class Bc6Fit {
  final int[] ends = new int[6];
  final int[] minimum = new int[3];
  final int[] maximum = new int[3];
  private final double[] mean = new double[3];
  private final double[] axis = new double[3];
  private final double[] cov = new double[6];
  private final double[] left = new double[3];
  private final double[] right = new double[3];
  private final double[] sums = new double[6];

  void fit(int[][] pixels, int mask, int anchor, int bits, int iterations) {
    if (mask == 0) {
      java.util.Arrays.fill(ends, 0);
      return;
    }
    int count = Integer.bitCount(mask);
    java.util.Arrays.fill(mean, 0);
    java.util.Arrays.fill(cov, 0);
    java.util.Arrays.fill(minimum, Integer.MAX_VALUE);
    java.util.Arrays.fill(maximum, Integer.MIN_VALUE);
    for (int m = mask; m != 0; m &= m - 1) {
      int[] p = pixels[Integer.numberOfTrailingZeros(m)];
      for (int c = 0; c < 3; c++) {
        mean[c] += p[c];
        minimum[c] = Math.min(minimum[c], p[c]);
        maximum[c] = Math.max(maximum[c], p[c]);
      }
    }
    for (int c = 0; c < 3; c++) {
      mean[c] /= count;
    }
    for (int m = mask; m != 0; m &= m - 1) {
      int[] p = pixels[Integer.numberOfTrailingZeros(m)];
      double x = p[0] - mean[0];
      double y = p[1] - mean[1];
      double z = p[2] - mean[2];
      cov[0] += x * x;
      cov[1] += x * y;
      cov[2] += x * z;
      cov[3] += y * y;
      cov[4] += y * z;
      cov[5] += z * z;
    }
    int dominant = cov[0] >= cov[3] ? 0 : 1;
    if (cov[5] > cov[dominant == 0 ? 0 : 3]) {
      dominant = 2;
    }
    java.util.Arrays.fill(axis, 0);
    axis[dominant] = 1;
    for (int i = 0; i < 6; i++) {
      double x = cov[0] * axis[0] + cov[1] * axis[1] + cov[2] * axis[2];
      double y = cov[1] * axis[0] + cov[3] * axis[1] + cov[4] * axis[2];
      double z = cov[2] * axis[0] + cov[4] * axis[1] + cov[5] * axis[2];
      double scale = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
      if (scale == 0) {
        break;
      }
      axis[0] = x / scale;
      axis[1] = y / scale;
      axis[2] = z / scale;
    }
    double low = Double.POSITIVE_INFINITY;
    double high = Double.NEGATIVE_INFINITY;
    for (int m = mask; m != 0; m &= m - 1) {
      int[] p = pixels[Integer.numberOfTrailingZeros(m)];
      double t = 0;
      for (int c = 0; c < 3; c++) {
        t += (p[c] - mean[c]) * axis[c];
      }
      low = Math.min(low, t);
      high = Math.max(high, t);
    }
    double norm = axis[0] * axis[0] + axis[1] * axis[1] + axis[2] * axis[2];
    for (int c = 0; c < 3; c++) {
      left[c] = mean[c] + low * axis[c] / norm;
      right[c] = mean[c] + high * axis[c] / norm;
    }
    for (int i = 0; i < iterations; i++) {
      if (!leastSquares(pixels, mask, bits)) {
        break;
      }
    }
    double dot = 0;
    for (int c = 0; c < 3; c++) {
      dot += (2 * pixels[anchor][c] - left[c] - right[c]) * (right[c] - left[c]);
    }
    boolean reverse = (mask & (1 << anchor)) != 0 && dot > 0;
    for (int c = 0; c < 3; c++) {
      ends[c] = (int) Math.round(reverse ? right[c] : left[c]);
      ends[3 + c] = (int) Math.round(reverse ? left[c] : right[c]);
    }
  }

  private boolean leastSquares(int[][] pixels, int mask, int bits) {
    double length = 0;
    for (int c = 0; c < 3; c++) {
      axis[c] = right[c] - left[c];
      length += axis[c] * axis[c];
    }
    if (length < 1) {
      return false;
    }
    double scale = ((1 << bits) - 1) / length;
    java.util.Arrays.fill(sums, 0);
    int aa = 0;
    int ab = 0;
    int bb = 0;
    for (int m = mask; m != 0; m &= m - 1) {
      int[] p = pixels[Integer.numberOfTrailingZeros(m)];
      double dot = 0;
      for (int c = 0; c < 3; c++) {
        dot += (p[c] - left[c]) * axis[c];
      }
      int index = Math.clamp((int) (dot * scale + 0.5), 0, (1 << bits) - 1);
      int b = Bc7Format.WEIGHTS[bits][index];
      int a = 64 - b;
      aa += a * a;
      ab += a * b;
      bb += b * b;
      for (int c = 0; c < 3; c++) {
        sums[c] += a * p[c];
        sums[c + 3] += b * p[c];
      }
    }
    double determinant = (double) aa * bb - (double) ab * ab;
    if (determinant == 0) {
      return false;
    }
    for (int c = 0; c < 3; c++) {
      left[c] = 64 * (bb * sums[c] - ab * sums[c + 3]) / determinant;
      right[c] = 64 * (aa * sums[c + 3] - ab * sums[c]) / determinant;
    }
    return true;
  }
}
