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
            for (int a = 0; a <= maximum; a++) {
              for (int b = 0; b <= maximum; b++) {
                if (Integer.compare(a, b) + 1 != rel) {
                  continue;
                }
                int v = interpolant(expand(a, maximum), expand(b, maximum), mode == 1, k);
                int d = v - target;
                best = Math.min(best, (d * d << 12) | (a << 6) | b);
              }
            }
            values[mode][k][rel][target] = best;
          }
        }
      }
    }
    return values;
  }

  static int fit(int[] rgb, boolean four, boolean blackAllowed, boolean explicitAlpha) {
    int mode = four ? 1 : 0;
    int best = Integer.MAX_VALUE;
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
            if (error < best) {
              best = error;
              int a = ((red >>> 6 & 31) << 11) | ((green >>> 6 & 63) << 5) | (blue >>> 6 & 31);
              int z = ((red & 31) << 11) | ((green & 63) << 5) | (blue & 31);
              result = (z << 16) | a;
            }
          }
        }
      }
    }
    return result;
  }
}
