package org.dynamisengine.texture.mip;

import java.lang.foreign.MemorySegment;
import java.math.BigInteger;

/** Fits the alpha scale using exact ratios and the 24 midpoints of M1's search. */
final class IntegerCoverage {
  private static final int ONE = 1 << MipPlan.COVERAGE_BITS;

  private IntegerCoverage() {}

  static long count(MemorySegment pixels, int threshold, int scale) {
    long count = 0;
    for (long at = 12; at < pixels.byteSize(); at += 16) {
      if (scaled(pixels.get(IntegerPixels.Q24, at), scale) >= threshold) {
        count++;
      }
    }
    return count;
  }

  static long baseHits(MemorySegment base, int threshold) {
    return count(base, threshold, ONE);
  }

  private static int scaled(int alpha, int scale) {
    assert alpha >= 0 && alpha <= IntegerPixels.UNIT && scale >= 0 && scale <= 4 * ONE;
    long product = (long) alpha * scale;
    assert product >= 0 && product <= (long) IntegerPixels.UNIT * (4 * ONE);
    return (int) Math.min(IntegerPixels.UNIT, (product + ONE / 2) >> MipPlan.COVERAGE_BITS);
  }

  static void preserve(MemorySegment pixels, int threshold, long baseHits, long baseSize) {
    var numerator = BigInteger.valueOf(pixels.byteSize() / 16)
        .multiply(BigInteger.valueOf(baseHits));
    var qr = numerator.divideAndRemainder(BigInteger.valueOf(baseSize));
    long whole = qr[0].longValueExact();
    long twiceRemainder = 2 * qr[1].longValueExact();
    long ceil = whole + (twiceRemainder == 0 ? 0 : 1);
    long twice = whole * 2 + twiceRemainder / baseSize;
    boolean exact = twiceRemainder % baseSize == 0;
    int low = 0;
    int high = 4 * ONE;
    int best = low;
    long bestCount = count(pixels, threshold, low);
    for (int i = 0; i <= 24; i++) {
      int scale = i == 0 ? high : (low + high) / 2;
      long hits = count(pixels, threshold, scale);
      long sum = bestCount + hits;
      boolean tie = hits == bestCount || sum == twice && exact;
      boolean greaterCloser = sum < twice || sum == twice && !exact;
      if (tie ? scale < best : (hits > bestCount) == greaterCloser) {
        best = scale;
        bestCount = hits;
      }
      if (i > 0) {
        if (hits >= ceil) {
          high = scale;
        } else {
          low = scale;
        }
      }
    }
    for (long at = 12; at < pixels.byteSize(); at += 16) {
      int value = scaled(pixels.get(IntegerPixels.Q24, at), best);
      pixels.set(IntegerPixels.Q24, at, value);
    }
  }
}
