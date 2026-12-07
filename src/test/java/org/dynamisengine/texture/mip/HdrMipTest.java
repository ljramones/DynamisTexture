package org.dynamisengine.texture.mip;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.math.BigDecimal;
import java.nio.ByteOrder;
import java.util.OptionalDouble;
import java.util.Random;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.junit.jupiter.api.Test;

class HdrMipTest {
  private static final ValueLayout.OfFloat LE = ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  private static Image image(int w, int h, float[] values, Arena arena) {
    long stride = w * 16L + 3;
    var data = arena.allocate(stride * h, 4);
    for (int y = 0; y < h; y++) {
      for (int i = 0; i < w * 4; i++) data.set(LE, y * stride + i * 4L, values[y * w * 4 + i]);
    }
    return new Image(w, h, PixelFormat.RGBA32_SFLOAT, ColorSpace.LINEAR, stride, data);
  }

  private static MipSettings settings(MipSettings.Filter filter, int jobs) {
    return new MipSettings(filter, MipSettings.EdgeMode.MIRROR, true, OptionalDouble.empty(), false, jobs);
  }

  @Test void constantBoxAndLinearBaseConversion() {
    try (var arena = Arena.ofConfined()) {
      float[] values = new float[16 * 8 * 4];
      float[] rgba = {-3.25f, 1e10f, .0625f, -1f};
      for (int i = 0; i < values.length; i++) values[i] = rgba[i % 4];
      var src = image(16, 8, values, arena).withColorSpace(ColorSpace.SRGB);
      for (var level : HdrMipGenerator.generate(src, settings(MipSettings.Filter.BOX, 1), arena).levels()) {
        assertEquals(ColorSpace.LINEAR, level.colorSpace());
        assertEquals(PixelFormat.RGBA32_SFLOAT, level.format());
        for (int i = 0; i < level.width() * level.height() * 4; i++) {
          assertEquals(rgba[i % 4], level.pixels().get(LE, 4L * i));
        }
      }
      var ldr = new Image(1, 1, PixelFormat.RGB8_UNORM, ColorSpace.SRGB, 3,
          MemorySegment.ofArray(new byte[]{(byte) 128, 0, (byte) 255}));
      var linear = HdrMipGenerator.generate(ldr, MipSettings.defaults(), arena).levels().getFirst();
      assertEquals((float) StrictMath.pow((128 / 255.0 + .055) / 1.055, 2.4), linear.pixels().get(LE, 0));
      assertEquals(1f, linear.pixels().get(LE, 12));
    }
  }

  @Test void boxRoundsSubnormalProductsBeforeSumming() {
    try (var arena = Arena.ofConfined()) {
      float[] rgba = {Float.MIN_VALUE, 2 * Float.MIN_VALUE, 3 * Float.MIN_VALUE, 1};
      float[] pair = new float[8];
      System.arraycopy(rgba, 0, pair, 0, 4);
      System.arraycopy(rgba, 0, pair, 4, 4);
      var source = image(2, 1, pair, arena);
      var result = HdrMipGenerator.generate(source, settings(MipSettings.Filter.BOX, 1), arena);
      var reduced = result.levels().get(1).pixels();
      assertEquals(0f, reduced.get(LE, 0));
      assertEquals(2 * Float.MIN_VALUE, reduced.get(LE, 4));
      assertEquals(4 * Float.MIN_VALUE, reduced.get(LE, 8));
    }
  }

  private static float dot(float[] values, int offset, int stride, MipPlan.Taps row) {
    var indices = row.indices();
    var weights = row.weights();
    float sum = 0;
    for (long p = 0; p < indices.byteSize(); p += 4) {
      int at = indices.get(ValueLayout.JAVA_INT, p);
      var weight = BigDecimal.valueOf(weights.get(ValueLayout.JAVA_INT, p))
          .divide(BigDecimal.valueOf(16777216));
      var product = weight.multiply(new BigDecimal((double) values[offset + at * stride]));
      sum = new BigDecimal((double) sum).add(new BigDecimal((double) product.floatValue())).floatValue();
    }
    return sum;
  }

  @Test void boxMatchesDecimalAfterEveryMultiplyAndAdd() {
    int w = 17, h = 11;
    var random = new Random(42);
    float[] prev = new float[w * h * 4];
    for (int i = 0; i < prev.length; i++) prev[i] = Math.scalb(random.nextFloat() - .5f, random.nextInt(70) - 35);
    try (var arena = Arena.ofConfined()) {
      var src = image(w, h, prev, arena);
      var settings = settings(MipSettings.Filter.BOX, 2);
      var plan = MipGenerator.plan(w, h, src.format(), src.colorSpace(), settings);
      var chain = HdrMipGenerator.generate(src, settings, arena);
      for (int level = 1; level < plan.levels().size(); level++) {
        var target = plan.levels().get(level);
        int dw = target.width(), dh = target.height();
        float[] temp = new float[dw * h * 4], next = new float[dw * dh * 4];
        for (int y = 0; y < h; y++) {
          for (int x = 0; x < dw; x++) {
            for (int c = 0; c < 4; c++) {
              temp[4 * (y * dw + x) + c] = dot(prev, 4 * y * w + c, 4, target.horizontal().get(x));
            }
          }
        }
        for (int y = 0; y < dh; y++) {
          for (int x = 0; x < dw; x++) {
            for (int c = 0; c < 4; c++) {
              int i = 4 * (y * dw + x) + c;
              next[i] = dot(temp, 4 * x + c, 4 * dw, target.vertical().get(y));
              assertEquals(next[i], chain.levels().get(level).pixels().get(LE, 4L * i));
            }
          }
        }
        prev = next;
        w = dw;
        h = dh;
      }
    }
  }

  @Test void kaiserRingsBelowZeroAndBothFiltersAreBitIdenticalAtOneTwoEight() {
    float[] values = new float[37 * 23 * 4];
    for (int y = 0; y < 23; y++) {
      for (int c = 0; c < 4; c++) values[(37 * y + 18) * 4 + c] = 16f;
    }
    try (var arena = Arena.ofConfined()) {
      var src = image(37, 23, values, arena);
      for (var filter : MipSettings.Filter.values()) {
        var one = HdrMipGenerator.generate(src, settings(filter, 1), arena);
        if (filter == MipSettings.Filter.KAISER) {
          var first = one.levels().get(1);
          boolean negative = false;
          for (int x = 0; x < first.width(); x++) negative |= first.pixels().get(LE, 16L * x) < 0;
          assertTrue(negative);
        }
        for (int workers : new int[]{2, 8}) {
          var chain = HdrMipGenerator.generate(src, settings(filter, workers), arena);
          for (int i = 0; i < chain.levels().size(); i++) {
            assertEquals(-1L, one.levels().get(i).pixels().mismatch(chain.levels().get(i).pixels()));
          }
        }
      }
    }
  }

  @Test void rangeAndUsageRejections() {
    try (var arena = Arena.ofConfined()) {
      double bound = (double) Float.MAX_VALUE * 4 / 9;
      float allowed = (float) bound;
      if (allowed > bound) allowed = Math.nextDown(allowed);
      var good = image(1, 1, new float[]{-allowed, allowed, -0f, 1f}, arena);
      var base = HdrMipGenerator.generate(good, MipSettings.defaults(), arena).levels().getFirst();
      assertEquals(-0f, base.pixels().get(LE, 8));
      for (float bad : new float[]{Math.nextUp(allowed), -Math.nextUp(allowed), Float.NaN,
          Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Math.scalb(255.5f, 119)}) {
        float[] values = new float[16];
        values[14] = bad;
        var src = image(2, 2, values, arena);
        var ex = assertThrows(IllegalArgumentException.class, () -> HdrMipGenerator.generate(src, MipSettings.defaults(), arena));
        assertTrue(ex.getMessage().contains("x=1, y=1, channel=B"));
      }
      for (boolean normal : new boolean[]{true, false}) {
        var bad = new MipSettings(MipSettings.Filter.BOX, MipSettings.EdgeMode.CLAMP, true,
            normal ? OptionalDouble.empty() : OptionalDouble.of(.5), normal, 1);
        assertThrows(IllegalArgumentException.class, () -> HdrMipGenerator.generate(good, bad, arena));
      }
    }
  }
}
