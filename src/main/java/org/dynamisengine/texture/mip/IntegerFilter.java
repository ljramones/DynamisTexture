package org.dynamisengine.texture.mip;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Arrays;

/** Separable filter over packed UNORM16. Premultiply in UNORM16 before the horizontal pass. */
final class IntegerFilter {
  private IntegerFilter() {}

  static void horizontal(MemorySegment src, int width, MipPlan.Level level, int y,
      MemorySegment straight, MemorySegment products) {
    var sums = new int[4];
    var premult = new int[3];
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
            premult[c] += w * Integer.divideUnsigned(colour * alpha + 32767, 65535);
          }
        }
      }
      long pixel = level.width() * (long) y + x;
      for (int c = 0; c < 4; c++) {
        straight.setAtIndex(ValueLayout.JAVA_INT, pixel * 4 + c, (sums[c] + 8192) >> 14);
      }
      if (products != null) {
        for (int c = 0; c < 3; c++) {
          products.setAtIndex(ValueLayout.JAVA_INT, pixel * 3 + c, (premult[c] + 8192) >> 14);
        }
      }
    }
  }

  private static int unpremultiply(int component, int alpha) {
    if (component > 65535) {
      // Use the smaller complement; half-way ties round up in the original quotient.
      int complement = (alpha - component) * 65535 + (alpha - 1) / 2;
      return 65535 - Integer.divideUnsigned(complement, alpha);
    }
    return Integer.divideUnsigned(component * 65535 + alpha / 2, alpha);
  }

  static void vertical(MemorySegment dst, MipPlan.Level level, int y, MemorySegment straight,
      MemorySegment products, boolean normal) {
    var sums = new int[4];
    var premult = new int[3];
    var taps = level.vertical().get(y);
    for (int x = 0; x < level.width(); x++) {
      Arrays.fill(sums, 0);
      Arrays.fill(premult, 0);
      for (int j = 0; j < taps.weights.length; j++) {
        long pixel = (long) taps.indices[j] * level.width() + x;
        int w = taps.weights[j];
        for (int c = 0; c < 4; c++) {
          sums[c] += w * straight.getAtIndex(ValueLayout.JAVA_INT, pixel * 4 + c);
        }
        if (products != null) {
          for (int c = 0; c < 3; c++) {
            premult[c] += w * products.getAtIndex(ValueLayout.JAVA_INT, pixel * 3 + c);
          }
        }
      }
      long at = ((long) y * level.width() + x) * 8;
      int alpha = (sums[3] + 8192) >> 14;
      for (int c = 0; c < 4; c++) {
        int value = (sums[c] + 8192) >> 14;
        if (products != null && c < 3 && alpha != 0) {
          int premultiplied = (premult[c] + 8192) >> 14;
          int denominator = Math.abs(alpha);
          int signed = alpha < 0 ? -premultiplied : premultiplied;
          if (signed <= 0) {
            value = 0;
          } else if (signed >= denominator) {
            value = 65535;
          } else {
            value = unpremultiply(signed, denominator);
          }
        }
        dst.set(IntegerPixels.U16, at + 2 * c, (short) Math.clamp(value, 0, 65535));
      }
      if (normal) {
        IntegerPixels.normalize(dst, at);
      }
    }
  }
}
