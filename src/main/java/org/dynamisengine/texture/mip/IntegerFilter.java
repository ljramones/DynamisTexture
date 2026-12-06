package org.dynamisengine.texture.mip;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Arrays;

/** Separable Q14 filter over straight UNORM16 and exact colour-alpha products. */
final class IntegerFilter {
  private IntegerFilter() {}

  static void horizontal(MemorySegment src, int width, MipPlan.Level level, int y,
      MemorySegment straight, MemorySegment products) {
    var sums = new int[4];
    var premult = new long[3];
    int channels = products == null ? 4 : 5;
    for (int x = 0; x < level.width(); x++) {
      Arrays.fill(sums, 0);
      Arrays.fill(premult, 0);
      var taps = level.horizontal().get(x);
      for (int j = 0; j < taps.weights.length; j++) {
        long at = (width * (long) y + taps.indices[j]) * 8;
        int w = taps.weights[j];
        int alpha = src.get(IntegerPixels.U16, at + 6) & 65535;
        sums[3] += w * alpha;
        for (int c = 0; c < 3; c++) {
          int colour = src.get(IntegerPixels.U16, at + c * 2) & 65535;
          sums[c] += w * colour;
          if (products != null) {
            premult[c] += w * Integer.toUnsignedLong(colour * alpha);
          }
        }
      }
      long pixel = level.width() * (long) y + x;
      for (int c = 0; c < 4; c++) {
        straight.setAtIndex(ValueLayout.JAVA_INT, pixel * channels + c, (sums[c] + 8192) >> 14);
      }
      if (products != null) {
        // Retain the discarded fraction for the divisor used by weighted RGB.
        int remainder = ((sums[3] + 8192) & 16383) - 8192;
        straight.setAtIndex(ValueLayout.JAVA_INT, pixel * channels + 4, remainder);
        for (int c = 0; c < 3; c++) {
          products.setAtIndex(ValueLayout.JAVA_LONG, pixel * 3 + c, (premult[c] + 8192) >> 14);
        }
      }
    }
  }

  private static int unpremultiply(long verticalProduct, long alphaQ28) {
    long numerator = verticalProduct << 14;
    if (alphaQ28 < 0) {
      numerator = -numerator;
      alphaQ28 = -alphaQ28;
    }
    return Math.clamp(Math.floorDiv(numerator + alphaQ28 / 2, alphaQ28), 0, 65535);
  }

  static void vertical(MemorySegment dst, MipPlan.Level level, int y, MemorySegment straight,
      MemorySegment products, boolean normal) {
    var sums = new int[4];
    var premult = new long[3];
    int channels = products == null ? 4 : 5;
    var taps = level.vertical().get(y);
    for (int x = 0; x < level.width(); x++) {
      Arrays.fill(sums, 0);
      Arrays.fill(premult, 0);
      int residualSum = 0;
      for (int j = 0; j < taps.weights.length; j++) {
        long pixel = (long) taps.indices[j] * level.width() + x;
        int w = taps.weights[j];
        for (int c = 0; c < 4; c++) {
          sums[c] += w * straight.getAtIndex(ValueLayout.JAVA_INT, pixel * channels + c);
        }
        if (products != null) {
          residualSum += w * straight.getAtIndex(ValueLayout.JAVA_INT, pixel * channels + 4);
          for (int c = 0; c < 3; c++) {
            premult[c] += w * products.getAtIndex(ValueLayout.JAVA_LONG, pixel * 3 + c);
          }
        }
      }
      long at = ((long) y * level.width() + x) * 8;
      long divisor = products == null ? 0 : ((long) sums[3] << 14) + residualSum;
      for (int c = 0; c < 4; c++) {
        int value = (sums[c] + 8192) >> 14;
        if (c < 3 && divisor != 0) {
          value = unpremultiply(premult[c], divisor);
        }
        dst.set(IntegerPixels.U16, at + 2 * c, (short) Math.clamp(value, 0, 65535));
      }
      if (normal) {
        IntegerPixels.normalize(dst, at);
      }
    }
  }
}
