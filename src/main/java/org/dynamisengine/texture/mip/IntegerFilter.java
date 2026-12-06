package org.dynamisengine.texture.mip;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Arrays;

/** Both separable passes operate on Q24 channels, including premultiplied colour. */
final class IntegerFilter {
  private static final int Q = IntegerPixels.UNIT;

  private IntegerFilter() {}

  // Assertions enable the checked-width path without changing device arithmetic.
  private static long accumulate(long sum, int w, int value) {
    assert Math.abs((long) w) <= 5L * Q / 4 && Math.abs((long) value) <= 5L * Q / 4;
    long term = (long) w * value;
    long result = sum + term;
    assert term == Math.multiplyExact((long) w, value) && result == Math.addExact(sum, term);
    assert Math.abs(result) <= 15L * Q * Q / 8;
    return result;
  }

  private static int rounded(long sum) {
    assert Math.abs(sum) <= 15L * Q * Q / 8;
    long value = (sum + Q / 2) >> 24;
    assert value == Math.toIntExact(value);
    return (int) value;
  }

  static void horizontal(MemorySegment src, int width, MipPlan.Level level, int y,
      MemorySegment intermediate, int channels) {
    var sums = new long[channels];
    for (int x = 0; x < level.width(); x++) {
      Arrays.fill(sums, 0);
      var taps = level.horizontal().get(x);
      for (int j = 0; j < taps.weights.length; j++) {
        long at = (width * (long) y + taps.indices[j]) * 16;
        int w = taps.weights[j];
        int alpha = src.get(IntegerPixels.Q24, at + 12);
        assert alpha >= 0 && alpha <= Q;
        sums[3] = accumulate(sums[3], w, alpha);
        for (int c = 0; c < 3; c++) {
          int colour = src.get(IntegerPixels.Q24, at + c * 4);
          assert colour >= 0 && colour <= Q;
          sums[c] = accumulate(sums[c], w, colour);
          if (channels == 7) {
            int premult = rounded((long) colour * alpha);
            sums[4 + c] = accumulate(sums[4 + c], w, premult);
          }
        }
      }
      long index = ((long) y * level.width() + x) * channels;
      for (int c = 0; c < channels; c++) {
        int value = rounded(sums[c]);
        assert value >= -Q / 4 && value <= 5 * Q / 4;
        intermediate.setAtIndex(ValueLayout.JAVA_INT, index + c, value);
      }
    }
  }

  static void vertical(MemorySegment dst, MipPlan.Level level, int y, MemorySegment intermediate,
      int channels, boolean normal) {
    var sums = new long[channels];
    var taps = level.vertical().get(y);
    for (int x = 0; x < level.width(); x++) {
      Arrays.fill(sums, 0);
      for (int j = 0; j < taps.weights.length; j++) {
        long index = ((long) taps.indices[j] * level.width() + x) * channels;
        for (int c = 0; c < channels; c++) {
          int v = intermediate.getAtIndex(ValueLayout.JAVA_INT, index + c);
          sums[c] = accumulate(sums[c], taps.weights[j], v);
        }
      }
      long at = ((long) y * level.width() + x) * 16;
      int alpha = rounded(sums[3]);
      for (int c = 0; c < 4; c++) {
        long value = rounded(sums[c]);
        if (channels == 7 && c < 3 && alpha != 0) {
          long numerator = (long) rounded(sums[4 + c]) * Q;
          long divisor = Math.abs((long) alpha);
          long biased = (alpha < 0 ? -numerator : numerator) + divisor / 2;
          assert Math.abs(biased) < (1L << 49);
          value = Math.floorDiv(biased, divisor);
        }
        dst.set(IntegerPixels.Q24, at + 4 * c, Math.clamp(value, 0, Q));
      }
      if (normal) {
        IntegerPixels.normalize(dst, at);
      }
    }
  }
}
