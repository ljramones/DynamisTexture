package org.dynamisengine.texture.image;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.internal.color.Transfer;
import org.junit.jupiter.api.Test;

class ImageTest {
  @Test void preservesExtentAndSharesReadOnlyPixels() {
    MemorySegment data = MemorySegment.ofArray(new byte[13]);
    var img = new Image(2, 2, PixelFormat.RGB8_UNORM, ColorSpace.SRGB, 7, data);
    var relabel = img.withColorSpace(ColorSpace.LINEAR);
    assertTrue(relabel.pixels().isReadOnly());
    data.set(ValueLayout.JAVA_BYTE, 12, (byte) 98);
    assertEquals(98, relabel.pixels().get(ValueLayout.JAVA_BYTE, 12));
    for (long[] bad : new long[][] {{-1, 1, 6}, {1, 0, 6}, {2, 2, 5}, {2, 3, 6},
        {1, 3, Long.MAX_VALUE}}) {
      assertThrows(IllegalArgumentException.class, () -> new Image((int) bad[0], (int) bad[1],
          PixelFormat.RGB8_UNORM, ColorSpace.SRGB, bad[2], data));
    }
  }

  @Test void checksLimitsOptionsAndErrorContext() {
    var options = DecodeOptions.defaults();
    assertEquals(new DecodeLimits(32768, 32768, 1L << 28, 2L << 30, 16L << 20, 1L << 30),
        options.limits());
    assertTrue(options.colorSpaceOverride().isEmpty());
    assertEquals(ColorSpace.LINEAR, options.colorSpace(ColorSpace.LINEAR).colorSpaceOverride().get());
    assertThrows(IllegalArgumentException.class, () -> options.colorSpace(null));
    assertTrue(assertThrows(IllegalArgumentException.class, () ->
        new DecodeLimits(1, 1, 1, 1, 0, 1)).getMessage().contains("maxMetadataBytes"));
    var ex = new TextureFormatException(TextureFormatException.Reason.MALFORMED, "sample", 8, "bad");
    assertEquals(TextureFormatException.Reason.MALFORMED, ex.reason());
    assertEquals(8, ex.offset());
    assertEquals("sample", ex.source());
    assertTrue(ex.getMessage().contains("sample"));
  }

  @Test void matchesIecTransferAndRoundTripsEveryCode() {
    assertEquals(0.2140411, Transfer.srgbToLinear(0.5), 1e-7);
    assertEquals(188, Transfer.linearToSrgb8(0.5));
    for (int i = 0; i < 256; i++) {
      double v = i / 255.0;
      double expected = v <= 0.04045 ? v / 12.92 : StrictMath.pow((v + 0.055) / 1.055, 2.4);
      assertEquals(expected, Transfer.fromSrgb8(i));
      assertEquals(i, Transfer.linearToSrgb8(Transfer.fromSrgb8(i)));
      assertEquals(i, Transfer.toUnorm8(v));
    }
  }

  @Test void expandsEveryLayoutAndHonoursStrideAlphaAndTransfer() {
    var floatLE = ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    var shortLE = ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    for (var format : PixelFormat.values()) {
      int channels = format.name().startsWith("RGBA") ? 4 : format.name().startsWith("RGB") ? 3 : format.name().startsWith("RG") ? 2 : 1;
      int bytes = format.name().contains("32") ? 4 : format.name().contains("16") ? 2 : 1;
      assertEquals(channels, format.channels());
      assertEquals(format.name().endsWith("_SNORM"), format.isSigned());
      assertEquals(channels * bytes, format.bytesPerPixel());
      assertEquals(bytes, format.bytesPerChannel());
      assertEquals(channels == 4, format.hasAlpha());
      assertEquals(format.name().endsWith("_SFLOAT"), format.isFloat());
      int stride = channels * bytes + 1;
      var data = Arena.ofAuto().allocate(stride * 2);
      for (int c = 0; c < channels; c++) {
        int offset = stride + c * bytes;
        switch (bytes) {
          case 1 -> data.set(ValueLayout.JAVA_BYTE, offset, (byte) (51 * (c + 1)));
          case 2 -> data.set(shortLE, offset, format.isFloat() ? Float.floatToFloat16((c + 1) / 5f) : (short) (13107 * (c + 1)));
          default -> {
            if (format.isFloat()) data.set(floatLE, offset, (c + 1) / 5f);
            else data.set(ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN), offset,
                (int) Math.round((c + 1) / 5.0 * (1 << 24)));
          }
        }
      }
      for (var space : ColorSpace.values()) {
        var src = new Image(1, 2, format, space, stride, data);
        if (format.isSigned()) {
          assertThrows(IllegalArgumentException.class, () -> Images.toWorking(src));
          continue;
        }
        var result = Images.toWorking(src);
        assertEquals(ColorSpace.LINEAR, result.colorSpace());
        assertEquals(PixelFormat.RGBA32_SFLOAT, result.format());
        for (int c = 0; c < 4; c++) {
          double v = c == 3 && channels < 4 ? 1 : channels == 1 ? 0.2 : (c + 1) / 5.0;
          if (format == PixelFormat.RGBA16_SFLOAT) v = Float.float16ToFloat(Float.floatToFloat16((float) v));
          if (channels == 2 && c == 2) v = 0;
          if (channels == 2 && c < 2) {
            float linear = result.pixels().get(floatLE, 16 + 4 * c);
            assertEquals(51 * (c + 1), space == ColorSpace.SRGB ? Transfer.linearToSrgb8(linear) : Transfer.toUnorm8(linear));
          }
          if (c < 3 && space == ColorSpace.SRGB) { v = Transfer.srgbToLinear(v); }
          assertEquals(v, result.pixels().get(floatLE, 16 + c * 4), 1e-7);
        }
      }
    }
  }
}
