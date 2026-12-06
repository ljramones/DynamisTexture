package org.dynamisengine.texture.mip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Path;
import java.util.OptionalDouble;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class PremultipliedMipTest {
  @ParameterizedTest @CsvSource({"BOX,1,55,4,2,68,1.0", "KAISER,1,50,21,2,214,172.89075916167", "KAISER,2,22,26,1,3,16.172672730691"})
  void leafStopTexels(MipSettings.Filter filter, int level, int x, int y, int channel, int expected, double expectedKappa)
      throws Exception {
    var image = ImageDecoders.decode(Path.of("src/test/resources/fixtures/mip/plant-leaves.png"),
        DecodeOptions.defaults()).image();
    var settings = new MipSettings(filter, MipSettings.EdgeMode.CLAMP,
        true, OptionalDouble.of(0.5), false, 1);
    try (var arena = Arena.ofConfined()) {
      var observations = new java.util.ArrayList<org.dynamisengine.texture.mip.oracle.MipGenerator.Footprint>();
      var old = org.dynamisengine.texture.mip.oracle.MipGenerator.generate(image, settings, arena, observations);
      var ref = org.dynamisengine.texture.mip.oracle.Quantize.toRgba8(old, ColorSpace.SRGB);
      var actual = Quantize.toRgba8(MipGenerator.generate(image, settings, arena), ColorSpace.SRGB);
      var mip = actual.levels().get(level);
      long at = y * mip.rowStride() + x * 4L + channel;
      int oracle = ref.levels().get(level).pixels().get(ValueLayout.JAVA_BYTE, at) & 255;
      int candidate = mip.pixels().get(ValueLayout.JAVA_BYTE, at) & 255;
      double kappa = observations.get(level - 1).kappa()[y * mip.width() + x];
      System.out.printf(java.util.Locale.ROOT, "PIN %s %d (%d,%d) oracle=%d candidate=%d kappa=%.14g%n",
          filter, level, x, y, oracle, candidate, kappa);
      assertEquals(expectedKappa, kappa, 1e-10);
      assertEquals(expected, oracle);
      assertEquals(expected, candidate);
    }
  }

  @ParameterizedTest @EnumSource(MipSettings.Filter.class)
  void allSrgbCodesSurviveSparseLowAlpha(MipSettings.Filter filter) {
    var settings = new MipSettings(filter, MipSettings.EdgeMode.WRAP, true,
        OptionalDouble.empty(), false, 1);
    for (int alpha = 1; alpha <= 2; alpha++) {
      for (int code = 0; code <= 255; code++) {
        byte[] rgba = new byte[4 * 4 * 4];
        for (int i = 0; i < 16; i++) {
          // One contributing texel per 2x2 group. Transparent RGB varies independently.
          boolean hit = (i % 2 == 0) && (i / 4 % 2 == 0);
          rgba[4 * i] = (byte) (hit ? code : 255 - code);
          rgba[4 * i + 3] = (byte) (hit ? alpha : 0);
        }
        var src = new Image(4, 4, PixelFormat.RGBA8_UNORM, ColorSpace.SRGB, 16,
            MemorySegment.ofArray(rgba));
        try (var arena = Arena.ofConfined()) {
          var output = Quantize.toRgba8(MipGenerator.generate(src, settings, arena), ColorSpace.SRGB);
          for (int level = 1; level < output.levels().size(); level++) {
            var pixels = output.levels().get(level).pixels();
            for (long at = 0; at < pixels.byteSize(); at += 4) {
              int value = pixels.get(ValueLayout.JAVA_BYTE, at) & 255;
              assertTrue(Math.abs(value - code) <= 1, filter + " alpha=" + alpha
                  + " code=" + code + " level=" + level + " actual=" + value);
            }
          }
        }
      }
    }
  }
}
