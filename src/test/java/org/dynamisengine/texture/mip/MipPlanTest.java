package org.dynamisengine.texture.mip;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.ValueLayout;
import java.util.Arrays;
import java.util.OptionalDouble;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.internal.color.Transfer;
import org.junit.jupiter.api.Test;

class MipPlanTest {
  @Test void thirdRemainderGoesToFirstTapAndRowsAreReadOnly() {
    var plan = MipGenerator.plan(3, 1, PixelFormat.R8_UNORM, ColorSpace.LINEAR,
        MipSettings.defaults());
    var last = plan.levels().getLast();
    var row = last.horizontal().getFirst();
    assertArrayEquals(new int[]{0, 1, 2}, row.indices().toArray(ValueLayout.JAVA_INT));
    assertArrayEquals(new int[]{5462, 5461, 5461}, row.weights().toArray(ValueLayout.JAVA_INT));
    assertArrayEquals(new int[]{16384}, last.vertical().getFirst().weights().toArray(ValueLayout.JAVA_INT));
    assertArrayEquals(new int[]{5592406, 5592405, 5592405}, row.weightedWeights().toArray(ValueLayout.JAVA_INT));
    assertTrue(row.weightedWeights().isReadOnly());
    assertTrue(row.weights().isReadOnly());
    assertTrue(row.indices().isReadOnly());
    assertThrows(UnsupportedOperationException.class, () -> plan.levels().clear());
  }

  @Test void kaiserRowsHaveUnitGainAndBothTransferTablesMatchM1() {
    var settings = new MipSettings(MipSettings.Filter.KAISER, MipSettings.EdgeMode.WRAP,
        true, OptionalDouble.of(0.5), false, 1);
    var plan = MipGenerator.plan(37, 15, PixelFormat.RGBA16_UNORM, ColorSpace.SRGB, settings);
    assertEquals(32768, plan.threshold());
    for (var level : plan.levels()) {
      for (var axis : java.util.List.of(level.horizontal(), level.vertical())) {
        for (var row : axis) {
          assertEquals(1 << 24, Arrays.stream(row.weightedWeights().toArray(ValueLayout.JAVA_INT)).sum());
          assertEquals(16384, Arrays.stream(row.weights().toArray(ValueLayout.JAVA_INT)).sum());
        }
      }
    }
    var lut8 = plan.srgb8ToLinear();
    for (int c = 0; c <= 255; c++) {
      assertEquals(Math.round(65535 * Transfer.fromSrgb8(c)), lut8.getAtIndex(ValueLayout.JAVA_INT, c));
    }
    var lut16 = plan.srgb16ToLinear();
    int code = 0;
    var thresholds = plan.srgb8Thresholds();
    for (int v = 0; v <= 65535; v++) {
      assertEquals(Math.round(65535 * Transfer.srgbToLinear(v / 65535.0)),
          lut16.getAtIndex(ValueLayout.JAVA_INT, v));
      if (code < 255 && v >= thresholds.getAtIndex(ValueLayout.JAVA_INT, code)) {
        code++;
      }
      assertEquals(Transfer.linearToSrgb8(v / 65535.0), code);
      int s = (int) Math.copySign(Math.floor(127 * Math.abs((2 * v - 65535) / 65535.0) + 0.5),
          2 * v - 65535);
      assertEquals(s, IntegerPixels.snorm8(v));
    }
  }
}
