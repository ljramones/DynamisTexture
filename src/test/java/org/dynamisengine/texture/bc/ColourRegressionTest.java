package org.dynamisengine.texture.bc;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ColourRegressionTest {
  static Stream<Arguments> cases() {
    var cases = Stream.<Arguments>builder();
    for (String crop : new String[]{"albedo", "normal", "cutout"}) {
      for (var format : new BlockFormat[]{BlockFormat.BC1, BlockFormat.BC2, BlockFormat.BC3}) {
        for (var q : BlockQuality.values()) {
          cases.add(Arguments.of(crop, format, q));
        }
      }
    }
    return cases.build();
  }

  @ParameterizedTest(name = "{0} {1} {2}")
  @MethodSource("cases")
  void corpusCropAlphaHashAndDecodedFloor(String crop, BlockFormat format, BlockQuality quality) throws Exception {
    var src = Bc7Fixtures.crop(crop);
    byte[] source = src.pixels().toArray(ValueLayout.JAVA_BYTE);
    boolean cutout = crop.equals("cutout");
    if (cutout && format == BlockFormat.BC1) {
      for (int i = 3; i < source.length; i += 4) {
        source[i] = (byte) ((source[i] & 255) >= 128 ? 255 : 0);
      }
      src = Bc7Fixtures.image(src.width(), src.height(), source);
    }
    var policy = cutout ? AlphaPolicy.PRESERVE : AlphaPolicy.NONE;
    var encoded = BlockEncoder.encode(src, format, new BlockSettings(quality, policy, 1));
    for (int workers : new int[]{2, 8, Runtime.getRuntime().availableProcessors()}) {
      var parallel = BlockEncoder.encode(src, format, new BlockSettings(quality, policy, workers));
      assertEquals(-1L, encoded.mismatch(parallel), "workers=" + workers);
    }
    var vk = BlockEncoder.vkFormat(format, src, policy);
    var decoded = BlockDecoder.decode(vk, encoded, src.width(), src.height()).pixels().toArray(ValueLayout.JAVA_BYTE);
    long squared = 0;
    int channels = format == BlockFormat.BC1 ? 3 : 4;
    for (int i = 0; i < source.length; i += 4) {
      int alpha = source[i + 3] & 255, actual = decoded[i + 3] & 255;
      if (!cutout || format == BlockFormat.BC1) {
        assertEquals(alpha, actual);
      } else if (format == BlockFormat.BC2) {
        assertEquals(17 * ((15 * alpha + 127) / 255), actual);
      } else {
        int x = i / 4 % src.width(), y = i / 4 / src.width();
        boolean binary = true;
        for (int row = y & ~3; row < (y & ~3) + 4; row++) {
          for (int col = x & ~3; col < (x & ~3) + 4; col++) {
            int a = source[4 * (row * src.width() + col) + 3] & 255;
            binary &= a == 0 || a == 255;
          }
        }
        if (binary) {
          assertEquals(alpha, actual);
        }
      }
      for (int c = 0; c < channels; c++) {
        int delta = (source[i + c] & 255) - (decoded[i + c] & 255);
        squared += delta * delta;
      }
    }
    double psnr = 10 * StrictMath.log10(65025.0 * channels * (source.length / 4) / squared);
    String key = crop + "\t" + format + "\t" + quality;
    String row = Files.readAllLines(Bc7Fixtures.ROOT.resolve("colour-regression.tsv")).stream()
        .filter(line -> line.startsWith(key + "\t")).findFirst().orElseThrow();
    String[] guard = row.split("\t");
    assertEquals(guard[3], Bc7Fixtures.sha(encoded));
    assertTrue(psnr >= Double.parseDouble(guard[4]), row + " measured " + psnr);
  }
}
