package org.dynamisengine.texture.image;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

class FloatImageTest {
  @Test void nonFiniteDiagnosticsIncludeCoordinatesAndChannelAtBothWidths() {
    try (var arena = Arena.ofConfined()) {
      for (var format : new PixelFormat[]{PixelFormat.RGBA16_SFLOAT, PixelFormat.RGBA32_SFLOAT}) {
        var pixels = arena.allocate(128);
        int bytes = format.bytesPerChannel();
        long stride = 8L * bytes + 1;
        var image = new Image(2, 2, format, ColorSpace.LINEAR, stride, pixels);
        for (int c = 0; c < 4; c++) {
          long at = stride + (4L + c) * bytes;
          for (float v : new float[]{-2f, Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY}) {
            if (bytes == 2) {
              pixels.set(ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN), at, Float.floatToFloat16(v));
            } else {
              pixels.set(ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN), at, v);
            }
            if (Float.isFinite(v)) {
              Images.requireFinite(image);
              assertEquals(v, Images.toWorking(image, arena).pixels().get(
                  ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN), 48 + c * 4));
            } else {
              var err = assertThrows(IllegalArgumentException.class, () -> Images.requireFinite(image));
              assertTrue(err.getMessage().contains("x=1, y=1, channel=" + "RGBA".charAt(c)));
            }
          }
          pixels.asSlice(at, bytes).fill((byte) 0);
        }
      }
    }
  }
}
