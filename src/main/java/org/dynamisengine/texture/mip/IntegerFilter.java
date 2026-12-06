package org.dynamisengine.texture.mip;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Arrays;

/** Separable Q14 filter for straight channels and Q24 filter for alpha-weighted colour. */
final class IntegerFilter {
  private static final int FINE = MipPlan.WEIGHTED_ONE;
  private static final int MASK = FINE - 1;

  private IntegerFilter() {}

  static void horizontal(MemorySegment src, int width, MipPlan.Level level, int y,
      MemorySegment straight, MemorySegment products) {
    var sums = new int[4];
    var premult = new long[3];
    for (int x = 0; x < level.width(); x++) {
      Arrays.fill(sums, 0);
      Arrays.fill(premult, 0);
      long fineAlpha = 0;
      var taps = level.horizontal().get(x);
      for (int j = 0; j < taps.weights.length; j++) {
        long at = (width * (long) y + taps.indices[j]) * 8;
        int w = taps.weights[j];
        int alpha = src.get(IntegerPixels.U16, at + 6) & 65535;
        sums[3] += w * alpha;
        if (products != null) {
          fineAlpha += (long) taps.weighted[j] * alpha;
        }
        for (int c = 0; c < 3; c++) {
          int colour = src.get(IntegerPixels.U16, at + c * 2) & 65535;
          sums[c] += w * colour;
          if (products != null) {
            premult[c] += taps.weighted[j] * Integer.toUnsignedLong(colour * alpha);
          }
        }
      }
      long index = (level.width() * (long) y + x) * 4;
      for (int c = 0; c < 4; c++) {
        straight.setAtIndex(ValueLayout.JAVA_INT, index + c, (sums[c] + 8192) >> 14);
      }
      if (products != null) {
        for (int c = 0; c < 3; c++) {
          products.setAtIndex(ValueLayout.JAVA_LONG, index + c, (premult[c] + FINE / 2) >> 24);
        }
        products.setAtIndex(ValueLayout.JAVA_LONG, index + 3, fineAlpha);
      }
    }
  }

  // Divide by whole + fraction/FINE. A nonzero fractional divisor can round a code
  // below the estimate made using its integer part. Compare half-code boundaries exactly.
  private static int unpremultiply(long product, long whole, long fraction) {
    if (whole < 0) {
      product = -product;
      whole = -whole;
      if (fraction != 0) {
        whole--;
        fraction = FINE - fraction;
      }
    }
    if (product <= 0) {
      return 0;
    }
    int high = whole == 0 ? 65535 : (int) Math.min(65535, (product + whole / 2) / whole);
    if (fraction == 0 || high == 0 || reaches(product, whole, fraction, high)) {
      return high;
    }
    int low = 0;
    high--;
    while (low < high) {
      int middle = (low + high + 1) >>> 1;
      if (reaches(product, whole, fraction, middle)) {
        low = middle;
      } else {
        high = middle - 1;
      }
    }
    return low;
  }

  private static boolean reaches(long product, long whole, long fraction, int code) {
    int odd = 2 * code - 1;
    return 2 * product >= odd * whole + ((odd * fraction + MASK) >> 24);
  }

  static void vertical(MemorySegment dst, MipPlan.Level level, int y, MemorySegment straight,
      MemorySegment products, boolean normal) {
    var sums = new int[4];
    var premult = new long[3];
    var taps = level.vertical().get(y);
    for (int x = 0; x < level.width(); x++) {
      Arrays.fill(sums, 0);
      Arrays.fill(premult, 0);
      long whole = 0;
      long remainder = 0;
      for (int j = 0; j < taps.weights.length; j++) {
        long index = ((long) taps.indices[j] * level.width() + x) * 4;
        int w = taps.weights[j];
        for (int c = 0; c < 4; c++) {
          sums[c] += w * straight.getAtIndex(ValueLayout.JAVA_INT, index + c);
        }
        if (products != null) {
          int fine = taps.weighted[j];
          long alpha = products.getAtIndex(ValueLayout.JAVA_LONG, index + 3);
          whole += fine * (alpha >> 24);
          remainder += fine * (alpha & MASK);
          for (int c = 0; c < 3; c++) {
            premult[c] += fine * products.getAtIndex(ValueLayout.JAVA_LONG, index + c);
          }
        }
      }
      long at = ((long) y * level.width() + x) * 8;
      whole += remainder >> 24;
      long fraction = remainder & MASK;
      for (int c = 0; c < 4; c++) {
        int value = (sums[c] + 8192) >> 14;
        if (c < 3 && (whole != 0 || fraction != 0)) {
          value = unpremultiply(premult[c], whole, fraction);
        }
        dst.set(IntegerPixels.U16, at + 2 * c, (short) Math.clamp(value, 0, 65535));
      }
      if (normal) {
        IntegerPixels.normalize(dst, at);
      }
    }
  }
}
