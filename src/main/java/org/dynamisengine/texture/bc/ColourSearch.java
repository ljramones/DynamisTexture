package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.Arrays;

/** BC1 colour search and the unconditional four-colour plane of BC2/3. */
final class ColourSearch implements BlockDriver.Worker {
  private static final ValueLayout.OfLong LE = ValueLayout.JAVA_LONG_UNALIGNED
      .withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final int[] MAX = {31, 63, 31};
  private static final int[] SHIFT = {11, 5, 0};
  private final BlockFormat format;
  private final BlockQuality quality;
  private final AlphaPolicy alpha;
  private final ScalarSearch scalar;
  private final int[][] palette = new int[4][3];
  private final int[][] prefix = new int[3][17];
  private final int[] order = new int[16];
  private final double[] projection = new double[16];
  private final int[] mean = new int[3];
  private final int[][] parts = new int[3][9];
  private final int[][][] costs = new int[3][9][64];
  private final int[][] lower = new int[3][9];
  private final double[] left = new double[3];
  private final double[] right = new double[3];
  private int[][] pixels;
  private int opaqueMask;
  private int transparentMask;
  private boolean four;
  private boolean black;
  private int best;
  private int bestSpread;
  private long block;
  private int count;
  private int sumSquares;

  ColourSearch(BlockFormat format, BlockSettings settings) {
    this.format = format;
    quality = settings.quality();
    alpha = settings.alphaPolicy();
    scalar = format == BlockFormat.BC3 ? new ScalarSearch(quality, false, 1) : null;
  }

  @Override
  public void encode(int[][] source, int mask, MemorySegment output, long offset) {
    pixels = source;
    opaqueMask = mask;
    if (format == BlockFormat.BC1) {
      for (int bits = mask; bits != 0; bits &= bits - 1) {
        int i = Integer.numberOfTrailingZeros(bits);
        int a = pixels[i][3];
        if (a == 0 && alpha == AlphaPolicy.PRESERVE) {
          opaqueMask &= ~(1 << i);
        } else if (a != 255) {
          throw new IllegalArgumentException("BC1 " + alpha + " cannot encode alpha " + a);
        }
      }
    } else {
      long plane = 0;
      if (format == BlockFormat.BC3) {
        plane = alpha == AlphaPolicy.NONE ? 0xffffL : scalar.plane(pixels, mask, 3);
      } else {
        for (int bits = mask; bits != 0; bits &= bits - 1) {
          int i = Integer.numberOfTrailingZeros(bits);
          int nibble = alpha == AlphaPolicy.NONE ? 15 : (pixels[i][3] * 15 + 127) / 255;
          plane |= (long) nibble << (4 * i);
        }
      }
      output.set(LE, offset, plane);
      offset += 8;
    }
    transparentMask = mask ^ opaqueMask;
    int error = Integer.MAX_VALUE;
    int spread = Integer.MAX_VALUE;
    long winner = 0;
    if (transparentMask == 0) {
      search(true);
      error = best;
      spread = bestSpread;
      winner = block;
    }
    if (format == BlockFormat.BC1 && (error != 0 || spread != 0)) {
      search(false);
      if (best < error || (best == error && bestSpread < spread)) {
        winner = block;
      }
    }
    output.set(LE, offset, winner);
  }

  private void search(boolean fourColour) {
    four = fourColour;
    black = !four && alpha == AlphaPolicy.NONE;
    best = Integer.MAX_VALUE;
    bestSpread = Integer.MAX_VALUE;
    block = 0;
    if (opaqueMask == 0) {
      evaluate(0, 0);
      return;
    }
    int first = Integer.numberOfTrailingZeros(opaqueMask);
    boolean solid = true;
    for (int bits = opaqueMask; bits != 0; bits &= bits - 1) {
      int[] v = pixels[Integer.numberOfTrailingZeros(bits)];
      solid &= v[0] == pixels[first][0] && v[1] == pixels[first][1] && v[2] == pixels[first][2];
    }
    if (solid) {
      seedSolid(pixels[first]);
      return;
    }
    fit(opaqueMask);
    if (black && quality != BlockQuality.FAST && !unbeatable()) {
      int included = opaqueMask;
      for (int bits = opaqueMask; bits != 0; bits &= bits - 1) {
        int i = Integer.numberOfTrailingZeros(bits);
        if (((block >>> (32 + 2 * i)) & 3) == 3) {
          included &= ~(1 << i);
        }
      }
      if (included != opaqueMask && included != 0) {
        fit(included);
      }
    }
    if (quality != BlockQuality.FAST && !unbeatable()) {
      refine();
      if (quality == BlockQuality.BEST) {
        neighbours();
      }
    }
  }

  private boolean unbeatable() {
    return best == 0 && bestSpread == 0;
  }

  private void seedSolid(int[] rgb) {
    int pair = SolidColour.fit(rgb, four, black, format != BlockFormat.BC1);
    evaluate(pair & 65535, pair >>> 16);
  }

  private void fit(int included) {
    count = 0;
    sumSquares = 0;
    int sr = 0;
    int sg = 0;
    int sb = 0;
    int rr = 0;
    int rg = 0;
    int rb = 0;
    int gg = 0;
    int gb = 0;
    int bb = 0;
    for (int bits = included; bits != 0; bits &= bits - 1) {
      int i = Integer.numberOfTrailingZeros(bits);
      int r = pixels[i][0];
      int g = pixels[i][1];
      int b = pixels[i][2];
      sr += r;
      sg += g;
      sb += b;
      rr += r * r;
      rg += r * g;
      rb += r * b;
      gg += g * g;
      gb += g * b;
      bb += b * b;
      order[count++] = i;
    }
    sumSquares = rr + gg + bb;
    mean[0] = (sr + count / 2) / count;
    mean[1] = (sg + count / 2) / count;
    mean[2] = (sb + count / 2) / count;
    rr = count * rr - sr * sr;
    rg = count * rg - sr * sg;
    rb = count * rb - sr * sb;
    gg = count * gg - sg * sg;
    gb = count * gb - sg * sb;
    bb = count * bb - sb * sb;
    double r = rr >= Math.max(gg, bb) ? 1 : 0;
    double g = r == 0 && gg >= bb ? 1 : 0;
    double b = 1 - r - g;
    for (int iteration = 0; iteration < 6; iteration++) {
      double x = rr * r + rg * g + rb * b;
      double y = rg * r + gg * g + gb * b;
      double z = rb * r + gb * g + bb * b;
      double scale = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
      if (scale == 0) {
        break;
      }
      r = x / scale;
      g = y / scale;
      b = z / scale;
    }
    for (int i = 0; i < count; i++) {
      int texel = order[i];
      int[] v = pixels[texel];
      double key = v[0] * r + v[1] * g + v[2] * b;
      int j = i;
      while (j > 0 && key < projection[j - 1]) {
        projection[j] = projection[j - 1];
        order[j] = order[j - 1];
        j--;
      }
      projection[j] = key;
      order[j] = texel;
    }
    evaluate(quantize(pixels[order[0]]), quantize(pixels[order[count - 1]]));
    if (quality == BlockQuality.FAST || unbeatable()) {
      return;
    }
    seedSolid(mean);
    for (int c = 0; c < 3; c++) {
      for (int i = 0; i < count; i++) {
        prefix[c][i + 1] = prefix[c][i] + pixels[order[i]][c];
      }
    }
    // Every contiguous assignment to the ordered palette. BALANCED samples the split positions.
    int step = quality == BlockQuality.BEST ? 1 : Math.max(1, count / 4);
    for (int i = 0; i <= count; i += step) {
      for (int j = i; j <= count; j += step) {
        if (four) {
          for (int k = j; k <= count; k += step) {
            cluster(i, j, k, 3);
          }
        } else {
          cluster(i, j, j, 2);
        }
      }
    }
  }

  private void cluster(int i, int j, int k, int d) {
    int aa = d * d * i + (d - 1) * (d - 1) * (j - i) + k - j;
    int bb = j - i + 4 * (k - j) + d * d * (count - k);
    int ab = (d - 1) * (j - i) + 2 * (k - j);
    int det = aa * bb - ab * ab;
    if (det == 0) {
      return;
    }
    double explained = 0;
    for (int c = 0; c < 3; c++) {
      int[] p = prefix[c];
      int a = d * p[i] + (d - 1) * (p[j] - p[i]) + p[k] - p[j];
      int b = p[j] - p[i] + 2 * (p[k] - p[j]) + d * (p[count] - p[k]);
      double x = (double) (bb * a - ab * b) / det;
      double y = (double) (aa * b - ab * a) / det;
      explained += x * a + y * b;
      left[c] = d * x;
      right[c] = d * y;
    }
    // Even with unrestricted real endpoints this assignment cannot improve after integer
    // palette rounding if its residual norm exceeds the incumbent norm by sqrt(3*count)/2.
    double margin = 0.5 * StrictMath.sqrt(3.0 * count);
    if (sumSquares - explained <= best + margin * (2 * StrictMath.sqrt(best) + margin)) {
      evaluate(quantize(left), quantize(right));
    }
  }

  private void refine() {
    for (int round = 0; round < 8; round++) {
      final long start = block;
      int d = four ? 3 : 2;
      int aa = 0;
      int bb = 0;
      int ab = 0;
      Arrays.fill(left, 0);
      Arrays.fill(right, 0);
      for (int bits = opaqueMask; bits != 0; bits &= bits - 1) {
        int i = Integer.numberOfTrailingZeros(bits);
        int k = (int) (block >>> (32 + 2 * i)) & 3;
        if (!four && k == 3) {
          continue;
        }
        int b = k == 0 ? 0 : k == 1 ? d : k - 1;
        int a = d - b;
        aa += a * a;
        ab += a * b;
        bb += b * b;
        for (int c = 0; c < 3; c++) {
          left[c] += a * d * pixels[i][c];
          right[c] += b * d * pixels[i][c];
        }
      }
      int det = aa * bb - ab * ab;
      if (det == 0) {
        return;
      }
      for (int c = 0; c < 3; c++) {
        double u = left[c];
        double v = right[c];
        left[c] = (u * bb - v * ab) / det;
        right[c] = (v * aa - u * ab) / det;
      }
      evaluate(quantize(left), quantize(right));
      if (start == block) {
        return;
      }
    }
  }

  private static int quantize(int[] v) {
    return ((v[0] * 31 + 127) / 255 << 11) | ((v[1] * 63 + 127) / 255 << 5)
        | (v[2] * 31 + 127) / 255;
  }

  private static int quantize(double[] v) {
    int word = 0;
    for (int c = 0; c < 3; c++) {
      int code = Math.clamp((int) (Math.clamp(v[c], 0, 255) * MAX[c] / 255 + 0.5), 0, MAX[c]);
      word |= code << SHIFT[c];
    }
    return word;
  }

  private void evaluate(int first, int second) {
    int a = four ? Math.max(first, second) : Math.min(first, second);
    int b = first + second - a;
    if (a == b && four && format == BlockFormat.BC1) {
      if (a < 65535) {
        evaluate(a + 1, b);
      }
      if (b > 0) {
        evaluate(a, b - 1);
      }
      return;
    }
    int selectors = four && a == b ? 1 : four || black ? 4 : 3;
    int spread = 0;
    for (int c = 0; c < 3; c++) {
      int u = SolidColour.expand(a >>> SHIFT[c] & MAX[c], MAX[c]);
      int v = SolidColour.expand(b >>> SHIFT[c] & MAX[c], MAX[c]);
      spread = Math.max(spread, Math.abs(u - v));
      for (int k = 0; k < selectors; k++) {
        palette[k][c] = SolidColour.interpolant(u, v, four, k);
      }
    }
    int sum = 0;
    int indices = 0;
    for (int bits = transparentMask; bits != 0; bits &= bits - 1) {
      indices |= 3 << (2 * Integer.numberOfTrailingZeros(bits));
    }
    for (int bits = opaqueMask; bits != 0; bits &= bits - 1) {
      int i = Integer.numberOfTrailingZeros(bits);
      int error = Integer.MAX_VALUE;
      int chosen = 0;
      for (int k = 0; k < selectors; k++) {
        int r = pixels[i][0] - palette[k][0];
        int g = pixels[i][1] - palette[k][1];
        int blue = pixels[i][2] - palette[k][2];
        int sse = r * r + g * g + blue * blue;
        if (sse < error) {
          error = sse;
          chosen = k;
        }
      }
      sum += error;
      if (sum > best || (sum == best && spread >= bestSpread)) {
        return;
      }
      indices |= chosen << (2 * i);
    }
    best = sum;
    bestSpread = spread;
    block = (long) indices << 32 | (long) b << 16 | a;
  }

  private void neighbours() {
    long start;
    do {
      start = block;
      int a = (int) block & 65535;
      int b = (int) (block >>> 16) & 65535;
      int selectors = four || black ? 4 : 3;
      for (int c = 0; c < 3; c++) {
        for (int q = 0; q < 9; q++) {
          int u = Math.clamp((a >>> SHIFT[c] & MAX[c]) + q / 3 - 1, 0, MAX[c]);
          int v = Math.clamp((b >>> SHIFT[c] & MAX[c]) + q % 3 - 1, 0, MAX[c]);
          parts[c][q] = (u << 6) | v;
          int lo = 0;
          for (int bits = opaqueMask; bits != 0; bits &= bits - 1) {
            int i = Integer.numberOfTrailingZeros(bits);
            int min = Integer.MAX_VALUE;
            for (int k = 0; k < selectors; k++) {
              int d = pixels[i][c] - SolidColour.interpolant(SolidColour.expand(u, MAX[c]),
                  SolidColour.expand(v, MAX[c]), four, k);
              costs[c][q][4 * i + k] = d * d;
              min = Math.min(min, d * d);
            }
            lo += min;
          }
          lower[c][q] = lo;
        }
      }
      for (int r = 0; r < 9; r++) {
        for (int g = 0; g < 9; g++) {
          for (int blue = 0; blue < 9; blue++) {
            if (lower[0][r] + lower[1][g] + lower[2][blue] > best) {
              continue;
            }
            int sum = 0;
            for (int bits = opaqueMask; bits != 0 && sum <= best; bits &= bits - 1) {
              int at = 4 * Integer.numberOfTrailingZeros(bits);
              int min = Integer.MAX_VALUE;
              for (int k = 0; k < selectors; k++) {
                min = Math.min(min, costs[0][r][at + k] + costs[1][g][at + k]
                    + costs[2][blue][at + k]);
              }
              sum += min;
            }
            if (sum <= best) {
              int pr = parts[0][r];
              int pg = parts[1][g];
              int pb = parts[2][blue];
              evaluate((pr >>> 6 << 11) | (pg >>> 6 << 5) | (pb >>> 6),
                  ((pr & 63) << 11) | ((pg & 63) << 5) | (pb & 63));
            }
          }
        }
      }
    } while (block != start && !unbeatable());
  }
}
