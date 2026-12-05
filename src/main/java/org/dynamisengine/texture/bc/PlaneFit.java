package org.dynamisengine.texture.bc;

import java.util.Arrays;

/** Fits one independently indexed vector plane of one subset. Reused for each candidate. */
final class PlaneFit {
  private static final int[][][] QUANTIZED = quantization();
  final int[] low = new int[4];
  final int[] high = new int[4];
  final int[] indices = new int[16];
  private final int[][] points = new int[16][4];
  private final int[] texels = new int[16];
  private final int[] precision = new int[4];
  private final double[] mean = new double[4];
  private final double[] axis = new double[4];
  private final double[] product = new double[4];
  private final double[] start = new double[4];
  private final double[] end = new double[4];
  private final int[][] palette = new int[16][4];
  private final int[] code0 = new int[4];
  private final int[] code1 = new int[4];
  private final int[] trial = new int[16];
  private final boolean unusedAlpha;
  private final int[] minimum = new int[4];
  private final int[] maximum = new int[4];
  private int span;
  private int count;
  private int channels;
  private int exact;
  private int minAlpha;
  private int maxAlpha;

  PlaneFit(boolean unusedAlpha) {
    this.unusedAlpha = unusedAlpha;
  }

  private static int[][][] quantization() {
    // [effective precision][0=free, 1=even, 2=odd][target byte] -> endpoint code.
    int[][][] table = new int[9][3][256];
    for (int bits = 4; bits <= 8; bits++) {
      for (int parity = 0; parity < 3; parity++) {
        for (int value = 0; value < 256; value++) {
          int best = Integer.MAX_VALUE;
          for (int q = parity == 2 ? 1 : 0; q < (1 << bits); q += parity == 0 ? 1 : 2) {
            int error = Math.abs(value - Bc7Format.expand(q, bits));
            if (error < best) {
              best = error;
              table[bits][parity][value] = q;
            }
          }
        }
      }
    }
    return table;
  }

  void load(int[][] rgba, int mask, int rotation, int firstChannel, int dimensions,
      int mode, boolean binary) {
    count = 0;
    channels = dimensions;
    span = 0;
    exact = -1;
    minAlpha = 255;
    maxAlpha = 0;
    for (int bits = mask; bits != 0; bits &= bits - 1) {
      texels[count++] = Integer.numberOfTrailingZeros(bits);
    }
    for (int c = 0; c < channels; c++) {
      int stored = c + firstChannel;
      int source = stored;
      if (rotation != 0) {
        if (stored == 3) {
          source = rotation - 1;
        } else if (stored == rotation - 1) {
          source = 3;
        }
      }
      precision[c] = (stored == 3 ? Bc7Format.ALPHA_BITS[mode] : Bc7Format.RGB_BITS[mode])
          + (Bc7Format.pbits(mode) ? 1 : 0);
      int sum = 0;
      int lo = 255;
      int hi = 0;
      for (int i = 0; i < count; i++) {
        int v = rgba[texels[i]][source];
        points[i][c] = v;
        sum += v;
        lo = Math.min(lo, v);
        hi = Math.max(hi, v);
        if (binary && source == 3) {
          exact = c;
          minAlpha = Math.min(v, minAlpha);
          maxAlpha = Math.max(v, maxAlpha);
        }
      }
      minimum[c] = lo;
      maximum[c] = hi;
      span = Math.max(span, hi - lo);
      mean[c] = count == 0 ? 0 : (double) sum / count;
    }
  }

  int fit(int mode, int bits, int iterations) {
    Arrays.fill(indices, 0);
    if (count == 0) {
      Arrays.fill(low, 0);
      Arrays.fill(high, 0);
      return 0;
    }
    estimate();
    boolean pbits = Bc7Format.pbits(mode);
    int best = Integer.MAX_VALUE;
    for (int step = 0; step < iterations; step++) {
      int previous = best;
      int combos = mode == 1 ? 2 : (pbits ? 4 : 1);
      for (int p = 0; p < combos; p++) {
        int p0 = pbits ? 1 + (p & 1) : 0;
        int p1 = mode == 1 ? p0 : (pbits ? 1 + (p >> 1) : 0);
        buildPalette(bits, p0, p1);
        int error = assign(bits, best);
        if (error < best) {
          best = error;
          save();
        }
      }
      if (best == 0 || best == previous || step + 1 == iterations || !refine(bits)) {
        break;
      }
    }
    if (iterations > 2 && (mode == 4 || mode == 5) && best > 0
        && span <= InteriorPalette.MAX_SPAN) {
      best = fitInterior(bits, best);
    }
    return best;
  }

  private void save() {
    System.arraycopy(code0, 0, low, 0, channels);
    System.arraycopy(code1, 0, high, 0, channels);
    for (int i = 0; i < count; i++) {
      indices[texels[i]] = trial[i];
    }
  }

  private int scoreCodes(int bits, int best) {
    for (int c = 0; c < channels; c++) {
      fillChannel(bits, c);
    }
    int error = assign(bits, best);
    if (error < best) {
      save();
      return error;
    }
    return best;
  }

  private int fitInterior(int bits, int best) {
    // A cluster narrower than the endpoint grid can fit between the two endpoints.
    // First place its centroid at an interior palette entry.
    for (int j = 1; j < (1 << (bits - 1)) && best > 0; j++) {
      for (int c = 0; c < channels; c++) {
        int pair = InteriorPalette.center(precision[c], bits, j, (int) (mean[c] + 0.5));
        code0[c] = pair >>> 8;
        code1[c] = pair & 255;
      }
      best = scoreCodes(bits, best);
    }
    if (channels == 1 && span > 0 && best > 0) {
      // Place the observed range on each pair of selector positions, including interior pairs.
      int pair = InteriorPalette.range(precision[0], bits, minimum[0], maximum[0]);
      code0[0] = pair >>> 8;
      code1[0] = pair & 255;
      best = scoreCodes(bits, best);
    }
    return best;
  }

  private void estimate() {
    // Seed the covariance power iteration from the sample farthest from the centroid.
    double radius = -1;
    for (int i = 0; i < count; i++) {
      double distance = 0;
      for (int c = 0; c < channels; c++) {
        double d = points[i][c] - mean[c];
        distance += d * d;
      }
      if (distance > radius) {
        radius = distance;
        for (int c = 0; c < channels; c++) {
          axis[c] = points[i][c] - mean[c];
        }
      }
    }
    for (int pass = 0; pass < 2 && radius > 0; pass++) {
      Arrays.fill(product, 0);
      for (int i = 0; i < count; i++) {
        double projection = project(i);
        for (int c = 0; c < channels; c++) {
          product[c] += projection * (points[i][c] - mean[c]);
        }
      }
      double scale = 0;
      for (int c = 0; c < channels; c++) {
        scale = Math.max(scale, Math.abs(product[c]));
      }
      if (scale > 0) {
        for (int c = 0; c < channels; c++) {
          axis[c] = product[c] / scale;
        }
      }
    }
    double lengthSquared = 0;
    for (int c = 0; c < channels; c++) {
      lengthSquared += axis[c] * axis[c];
    }
    double lo = 0;
    double hi = 0;
    for (int i = 0; i < count && lengthSquared > 0; i++) {
      double t = project(i) / lengthSquared;
      lo = Math.min(lo, t);
      hi = Math.max(hi, t);
    }
    for (int c = 0; c < channels; c++) {
      start[c] = mean[c] + lo * axis[c];
      end[c] = mean[c] + hi * axis[c];
    }
    pinAlpha();
  }

  private double project(int i) {
    double sum = 0;
    for (int c = 0; c < channels; c++) {
      sum += axis[c] * (points[i][c] - mean[c]);
    }
    return sum;
  }

  private void pinAlpha() {
    if (exact >= 0) {
      boolean reverse = start[exact] > end[exact];
      start[exact] = reverse ? maxAlpha : minAlpha;
      end[exact] = reverse ? minAlpha : maxAlpha;
    }
  }

  private void buildPalette(int bits, int parity0, int parity1) {
    for (int c = 0; c < channels; c++) {
      int depth = precision[c];
      code0[c] = QUANTIZED[depth][parity0][Math.clamp((int) (start[c] + 0.5), 0, 255)];
      code1[c] = QUANTIZED[depth][parity1][Math.clamp((int) (end[c] + 0.5), 0, 255)];
      fillChannel(bits, c);
    }
  }

  private void fillChannel(int bits, int c) {
    int[] weights = Bc7Format.WEIGHTS[bits];
    int a = Bc7Format.expand(code0[c], precision[c]);
    int b = Bc7Format.expand(code1[c], precision[c]);
    for (int j = 0; j < weights.length; j++) {
      palette[j][c] = Bc7Format.mix(a, b, weights[j]);
    }
  }

  private int assign(int bits, int ceiling) {
    int sum = 0;
    for (int i = 0; i < count; i++) {
      int nearest = Integer.MAX_VALUE;
      int[] point = points[i];
      for (int j = 0; j < (1 << bits); j++) {
        int[] entry = palette[j];
        if (exact >= 0 && (unusedAlpha ? entry[exact] < 254 : point[exact] != entry[exact])) {
          continue;
        }
        int error = 0;
        for (int c = 0; c < channels; c++) {
          int d = unusedAlpha && c == exact ? 0 : point[c] - entry[c];
          error += d * d;
        }
        if (error < nearest) {
          nearest = error;
          trial[i] = j;
        }
      }
      if (nearest >= ceiling - sum) {
        return Integer.MAX_VALUE;
      }
      sum += nearest;
    }
    return sum;
  }

  private boolean refine(int bits) {
    // Solve the two endpoint normal equations independently for each channel.
    int aa = 0;
    int ab = 0;
    int bb = 0;
    Arrays.fill(start, 0);
    Arrays.fill(end, 0);
    for (int i = 0; i < count; i++) {
      int b = Bc7Format.WEIGHTS[bits][indices[texels[i]]];
      int a = 64 - b;
      aa += a * a;
      ab += a * b;
      bb += b * b;
      for (int c = 0; c < channels; c++) {
        start[c] += a * points[i][c];
        end[c] += b * points[i][c];
      }
    }
    double determinant = (double) aa * bb - (double) ab * ab;
    if (determinant == 0) {
      return false;
    }
    for (int c = 0; c < channels; c++) {
      double x = start[c];
      double y = end[c];
      start[c] = 64 * (bb * x - ab * y) / determinant;
      end[c] = 64 * (aa * y - ab * x) / determinant;
    }
    pinAlpha();
    return true;
  }
}
