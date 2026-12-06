package org.dynamisengine.texture.bc;

import java.util.Arrays;

/** Quantized endpoint pairs for narrow clusters in modes 4 and 5. */
final class InteriorPalette {
  static final int MAX_SPAN = 32;
  private static final int[][][][] CENTER = centerCodes();
  private static final int[][][][] SCALAR = scalarRanges();

  private InteriorPalette() {}

  static int center(int depth, int bits, int index, int target) {
    return CENTER[depth][bits][index][target];
  }

  static int range(int depth, int bits, int min, int max) {
    return SCALAR[depth][bits][max - min][min];
  }

  private static int[][][][] centerCodes() {
    int[][][][] table = new int[9][4][][];
    for (int depth : new int[]{5, 6, 7, 8}) {
      for (int bits = 2; bits <= 3; bits++) {
        table[depth][bits] = new int[1 << (bits - 1)][256];
        for (int index = 1; index < table[depth][bits].length; index++) {
          int[] codes = table[depth][bits][index];
          int[] cost = new int[256];
          Arrays.fill(cost, Integer.MAX_VALUE);
          int weight = Bc7Format.WEIGHTS[bits][index];
          for (int a = 0; a < (1 << depth); a++) {
            for (int b = 0; b < (1 << depth); b++) {
              int decoded = Bc7Format.mix(Bc7Format.expand(a, depth), Bc7Format.expand(b, depth),
                  weight);
              int width = Math.abs(a - b);
              if (width < cost[decoded]) {
                cost[decoded] = width;
                codes[decoded] = (a << 8) | b;
              }
            }
          }
          for (int value = 0; value < 256; value++) {
            if (cost[value] == Integer.MAX_VALUE) {
              int d = 1;
              while ((value < d || cost[value - d] == Integer.MAX_VALUE)
                  && (value + d > 255 || cost[value + d] == Integer.MAX_VALUE)) {
                d++;
              }
              codes[value] = value >= d && cost[value - d] != Integer.MAX_VALUE
                  ? codes[value - d] : codes[value + d];
            }
          }
        }
      }
    }
    return table;
  }

  private static int[][][][] scalarRanges() {
    int[][][][] pairs = new int[9][4][][];
    for (int depth : new int[]{6, 8}) {
      for (int bits = 2; bits <= (depth == 6 ? 3 : 2); bits++) {
        pairs[depth][bits] = new int[MAX_SPAN + 1][256];
        int[] weights = Bc7Format.WEIGHTS[bits];
        int[] palette = new int[weights.length];
        for (int span = 1; span <= MAX_SPAN; span++) {
          for (int min = 0; min + span <= 255; min++) {
            int best = Integer.MAX_VALUE;
            for (int a = 0; a < weights.length - 1 && best > 0; a++) {
              for (int b = a + 1; b < weights.length && best > 0; b++) {
                double scale = (double) span / (weights[b] - weights[a]);
                int low = code(min - weights[a] * scale, depth);
                int high = code(min + (64 - weights[a]) * scale, depth);
                for (int j = 0; j < weights.length; j++) {
                  palette[j] = Bc7Format.mix(Bc7Format.expand(low, depth),
                      Bc7Format.expand(high, depth), weights[j]);
                }
                int error = 0;
                int j = 0;
                for (int v = min; v <= min + span && error < best; v++) {
                  while (j + 1 < palette.length && 2 * v >= palette[j] + palette[j + 1]) {
                    j++;
                  }
                  int d = v - palette[j];
                  error += d * d;
                }
                if (error < best) {
                  best = error;
                  pairs[depth][bits][span][min] = (low << 8) | high;
                }
              }
            }
          }
        }
      }
    }
    return pairs;
  }

  private static int code(double value, int depth) {
    int last = (1 << depth) - 1;
    return Math.clamp((int) StrictMath.floor(value * last / 255 + 0.5), 0, last);
  }
}
