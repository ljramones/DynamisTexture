package org.dynamisengine.texture.bc;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.util.stream.Stream;
import org.dynamisengine.texture.image.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ScalarRegressionTest {
  static Stream<Arguments> cases() {
    var cases = Stream.<Arguments>builder();
    for (String name : new String[]{"albedo", "normal", "cutout"}) {
      for (var layout : new PixelFormat[]{PixelFormat.R8_UNORM, PixelFormat.R8_SNORM,
          PixelFormat.RG8_UNORM, PixelFormat.RG8_SNORM}) {
        for (var q : BlockQuality.values()) {
          cases.add(Arguments.of(name, layout, q));
        }
      }
    }
    return cases.build();
  }

  @ParameterizedTest(name = "{0} {1} {2}")
  @MethodSource("cases")
  void cropHashAndDecodedFloor(String name, PixelFormat layout, BlockQuality quality) throws Exception {
    var rgba = Bc7Fixtures.crop(name);
    int n = layout.channels();
    var format = n == 1 ? BlockFormat.BC4 : BlockFormat.BC5;
    int first = n == 2 ? 0 : name.equals("cutout") ? 3 : 1;
    byte[] data = new byte[rgba.width() * rgba.height() * n];
    for (int i = 0; i < data.length; i++) {
      int v = rgba.pixels().get(ValueLayout.JAVA_BYTE, 4L * (i / n) + first + i % n) & 255;
      int numerator = (2 * v - 255) * 127;
      data[i] = layout.isSigned() ? (byte) ((numerator + Integer.signum(numerator) * 127) / 255) : (byte) v;
    }
    var image = new Image(rgba.width(), rgba.height(), layout, ColorSpace.LINEAR,
        (long) rgba.width() * n, MemorySegment.ofArray(data));
    var settings = new BlockSettings(quality, AlphaPolicy.NONE, 1);
    var blocks = BlockEncoder.encode(image, format, settings);
    var decoded = BlockDecoder.decode(BlockEncoder.vkFormat(format, image, AlphaPolicy.NONE),
        blocks, image.width(), image.height()).pixels().toArray(ValueLayout.JAVA_BYTE);
    long squared = 0;
    for (int i = 0; i < data.length; i++) {
      int d = layout.isSigned() ? data[i] - decoded[i] : (data[i] & 255) - (decoded[i] & 255);
      squared += d * d;
    }
    int range = layout.isSigned() ? 254 : 255;
    double psnr = 10 * StrictMath.log10((double) range * range * data.length / squared);
    String key = name + "\t" + layout + "\t" + quality;
    String row = Files.readAllLines(Bc7Fixtures.ROOT.resolve("scalar-regression.tsv")).stream()
        .filter(line -> line.startsWith(key + "\t")).findFirst().orElseThrow();
    String[] guard = row.split("\t");
    assertEquals(guard[3], Bc7Fixtures.sha(blocks));
    assertTrue(psnr >= Double.parseDouble(guard[4]), row + " measured " + psnr);
  }
}
