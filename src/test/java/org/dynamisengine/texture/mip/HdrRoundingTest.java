package org.dynamisengine.texture.mip;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.math.BigDecimal;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.ktx2.VkFormat;
import org.junit.jupiter.api.Test;

/** Decimal codebooks are independent of the production exponent extraction and JDK half converter. */
class HdrRoundingTest {
  private static final ValueLayout.OfShort SHORT = ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final ValueLayout.OfFloat FLOAT = ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final BigDecimal TWO = BigDecimal.valueOf(2);
  private static final VkFormat[] FORMATS = {VkFormat.R16G16B16A16_SFLOAT, VkFormat.R32G32B32A32_SFLOAT,
      VkFormat.B10G11R11_UFLOAT_PACK32, VkFormat.E5B9G9R9_UFLOAT_PACK32};

  private static BigDecimal dyadic(int mantissa, int power) {
    var n = BigDecimal.valueOf(mantissa);
    return power < 0 ? n.divide(TWO.pow(-power)) : n.multiply(TWO.pow(power));
  }

  // These midpoints are exactly representable in binary32. Comparing to their stored values
  // implements the decimal interval test without constructing decimals per random sample.
  private static float exact(BigDecimal decimal) {
    float value = decimal.floatValue();
    assertEquals(0, decimal.compareTo(new BigDecimal((double) value)));
    return value;
  }

  private static float[] midpoints(int bits) {
    int size = 31 << bits;
    var cuts = new float[size - 1];
    BigDecimal prev = BigDecimal.ZERO;
    for (int code = 1; code < size; code++) {
      int exp = code >> bits;
      int sig = (code & ((1 << bits) - 1)) + (exp == 0 ? 0 : 1 << bits);
      BigDecimal next = dyadic(sig, Math.max(1, exp) - 15 - bits);
      cuts[code - 1] = exact(next.add(prev).divide(TWO));
      prev = next;
    }
    return cuts;
  }

  private static final float[] HALF = midpoints(10);
  private static final float[] SIX = midpoints(6);
  private static final float[] FIVE = midpoints(5);
  private static final float[][] SHARED = new float[32][511];
  private static final float[] NEXT = new float[32];

  static {
    for (int exp = 0; exp < 32; exp++) {
      for (int m = 0; m < 511; m++) SHARED[exp][m] = exact(dyadic(2 * m + 1, exp - 25));
      NEXT[exp] = exact(dyadic(1023, exp - 25));
    }
  }

  private static int nearest(float x, float[] cuts, boolean even) {
    if (x < cuts[0]) return 0;
    if (x > cuts[cuts.length - 1]) return cuts.length;
    int i = Arrays.binarySearch(cuts, x);
    return i < 0 ? ~i : i + (even ? i & 1 : 1);
  }

  private static int half(float v) {
    return (Float.floatToRawIntBits(v) >>> 16 & 0x8000) | nearest(Math.abs(v), HALF, true);
  }

  private static int rgb9(float r, float g, float b) {
    float max = Math.max(r, Math.max(g, b));
    int pos = Arrays.binarySearch(NEXT, max);
    int exp = Math.min(31, pos < 0 ? ~pos : pos + 1);
    float[] cuts = SHARED[exp];
    return exp << 27 | nearest(b, cuts, false) << 18 | nearest(g, cuts, false) << 9 | nearest(r, cuts, false);
  }

  private static void equal(int expected, int actual, String kind, float value) {
    if (expected != actual) fail(kind + " at " + Float.toHexString(value) + ": expected "
        + Integer.toHexString(expected) + ", got " + Integer.toHexString(actual));
  }

  private static final class Batch {
    private final float[] input = new float[4 * 8192];
    private int n;

    void add(float r, float g, float b, float a) {
      input[4 * n] = r;
      input[4 * n + 1] = g;
      input[4 * n + 2] = b;
      input[4 * n + 3] = a;
      if (++n == input.length / 4) flush();
    }

    void flush() {
      if (n == 0) return;
      try (var arena = Arena.ofConfined()) {
        var pixels = arena.allocate(16L * n, 4);
        for (int i = 0; i < 4 * n; i++) pixels.set(FLOAT, 4L * i, input[i]);
        var image = new Image(n, 1, PixelFormat.RGBA32_SFLOAT, ColorSpace.LINEAR, 16L * n, pixels);
        var chain = new MipChain(List.of(image), arena);
        var out = Arrays.stream(FORMATS).map(f -> HdrQuantize.encode(chain, f).getFirst())
            .toArray(MemorySegment[]::new);
        for (int i = 0; i < n; i++) {
          int j = 4 * i;
          for (int c = 0; c < 4; c++) {
            float v = input[j + c];
            int actual = out[0].get(SHORT, 2L * (j + c)) & 65535;
            equal(half(v), actual, "decimal binary16", v);
            equal(Float.floatToFloat16(Math.clamp(v, -65504f, 65504f)) & 65535, actual, "JDK half", v);
            equal(Float.floatToRawIntBits(v), out[1].get(INT, 4L * (j + c)), "binary32", v);
          }
          float r = input[j], g = input[j + 1], b = input[j + 2];
          int packed = nearest(r, SIX, true) | nearest(g, SIX, true) << 11 | nearest(b, FIVE, true) << 22;
          equal(packed, out[2].get(INT, 4L * i), "R11G11B10", r);
          equal(rgb9(r, g, b), out[3].get(INT, 4L * i), "RGB9E5", r);
        }
      }
      n = 0;
    }
  }

  @Test void everyBinary16InputIncludingNonFiniteEncodings() {
    var batch = new Batch();
    for (int i = 0; i < 65536; i++) {
      float v = Float.float16ToFloat((short) i);
      if (Float.isFinite(v)) {
        batch.add(v, v, v, v);
      } else {
        try (var arena = Arena.ofConfined()) {
          var pixels = arena.allocate(16, 4);
          pixels.set(FLOAT, 8, v);
          var img = new Image(1, 1, PixelFormat.RGBA32_SFLOAT, ColorSpace.LINEAR, 16, pixels);
          var chain = new MipChain(List.of(img), arena);
          for (var f : FORMATS) assertThrows(IllegalArgumentException.class, () -> HdrQuantize.encode(chain, f));
        }
      }
    }
    batch.flush();
  }

  private static void around(Batch batch, float centre, float anchor) {
    float below = Math.nextDown(centre);
    for (float v : new float[]{Math.nextDown(below), below, centre, Math.nextUp(centre), Math.nextUp(Math.nextUp(centre))}) {
      batch.add(v, v, v, v);
      batch.add(v, anchor, v, -v);
      batch.add(anchor, v, anchor, -v);
      batch.add(-v, -v, -v, -v);
    }
  }

  @Test void twoUlpsAroundEveryBoundaryAndSaturationPoint() {
    var batch = new Batch();
    for (float[] cuts : new float[][]{HALF, SIX, FIVE}) for (float f : cuts) around(batch, f, 0);
    for (int exp = 0; exp < 32; exp++) {
      float anchor = exact(dyadic(300, exp - 24));
      for (float f : SHARED[exp]) around(batch, f, anchor);
      around(batch, NEXT[exp], anchor);
    }
    for (float f : new float[]{0, 64512, 65024, 65408, 65504}) around(batch, f, 0);
    batch.flush();
  }

  @Test void tenMillionSeededBinary32ValuesThroughEveryFormat() {
    var batch = new Batch();
    var rng = new Random(42);
    float[] values = new float[8192];
    for (int left = 10_000_000; left > 0; left -= values.length) {
      int count = Math.min(left, values.length);
      for (int i = 0; i < count; i++) {
        float v;
        do { v = Float.intBitsToFloat(rng.nextInt()); } while (!Float.isFinite(v));
        values[i] = v;
      }
      for (int i = 0; i < count; i++) {
        batch.add(values[i], values[(i + 1) % count], values[(i + 2) % count], values[(i + 3) % count]);
      }
    }
    batch.flush();
  }
}
