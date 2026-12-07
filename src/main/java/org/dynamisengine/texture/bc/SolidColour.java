package org.dynamisengine.texture.bc;

/** Optimal single-colour RGB565 endpoints, conditioned on selector and packed endpoint order. */
final class SolidColour {
  // Each entry packs squared error above the low twelve bits and two six-bit endpoint codes.
  private static final int[][][][] FIVE = table(31);
  private static final int[][][][] SIX = table(63);

  private SolidColour() {}

  static int expand(int value, int maximum) {
    return maximum == 31 ? (value << 3) | (value >>> 2) : (value << 2) | (value >>> 4);
  }

  static int interpolant(int u, int v, boolean four, int index) {
    return switch (index) {
      case 0 -> u;
      case 1 -> v;
      case 2 -> four ? (2 * u + v + 1) / 3 : (u + v) / 2;
      default -> four ? (u + 2 * v + 1) / 3 : 0;
    };
  }

  private static int[][][][] table(int maximum) {
    int[][][][] values = new int[2][4][3][256];
    for (int mode = 0; mode < 2; mode++) {
      for (int k = 0; k < 4; k++) {
        for (int rel = 0; rel < 3; rel++) {
          for (int target = 0; target < 256; target++) {
            int best = Integer.MAX_VALUE;
            int bestSpread = Integer.MAX_VALUE;
            for (int a = 0; a <= maximum; a++) {
              for (int b = 0; b <= maximum; b++) {
                if (Integer.compare(a, b) + 1 != rel) {
                  continue;
                }
                int u = expand(a, maximum);
                int v = expand(b, maximum);
                int delta = interpolant(u, v, mode == 1, k) - target;
                int error = delta * delta;
                int spread = Math.abs(u - v);
                if (error < (best >>> 12) || (error == (best >>> 12) && spread < bestSpread)) {
                  best = (error << 12) | (a << 6) | b;
                  bestSpread = spread;
                }
              }
            }
            values[mode][k][rel][target] = best;
          }
        }
      }
    }
    return values;
  }

  static int spread(int a, int b) {
    int red = Math.abs(expand(a >>> 11, 31) - expand(b >>> 11, 31));
    int green = Math.abs(expand(a >>> 5 & 63, 63) - expand(b >>> 5 & 63, 63));
    int blue = Math.abs(expand(a & 31, 31) - expand(b & 31, 31));
    return Math.max(red, Math.max(green, blue));
  }

  static int fit(int[] rgb, boolean four, boolean blackAllowed, boolean explicitAlpha) {
    int mode = four ? 1 : 0;
    int best = Integer.MAX_VALUE;
    int bestSpread = Integer.MAX_VALUE;
    int result = 0;
    int selectors = four || blackAllowed ? 4 : 3;
    for (int k = 0; k < selectors; k++) {
      for (int r = 0; r < 3; r++) {
        int red = FIVE[mode][k][r][rgb[0]];
        for (int g = 0; g < 3; g++) {
          int green = SIX[mode][k][g][rgb[1]];
          for (int b = 0; b < 3; b++) {
            // RGB565 is compared as an unsigned word, in R, G, B lexicographic order.
            int relation = r != 1 ? r : g != 1 ? g : b;
            boolean allowed = four ? relation == 2 || (explicitAlpha && relation == 1 && k == 0)
                : relation <= 1;
            if (!allowed) {
              continue;
            }
            int blue = FIVE[mode][k][b][rgb[2]];
            int error = (red >>> 12) + (green >>> 12) + (blue >>> 12);
            if (error <= best) {
              int a = ((red >>> 6 & 31) << 11) | ((green >>> 6 & 63) << 5) | (blue >>> 6 & 31);
              int z = ((red & 31) << 11) | ((green & 63) << 5) | (blue & 31);
              int spread = spread(a, z);
              if (error < best || spread < bestSpread) {
                best = error;
                bestSpread = spread;
                result = (z << 16) | a;
              }
            }
          }
        }
      }
    }
    return result;
  }
}
