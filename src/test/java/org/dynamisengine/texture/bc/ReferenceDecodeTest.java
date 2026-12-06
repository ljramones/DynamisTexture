package org.dynamisengine.texture.bc;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.dynamisengine.texture.ktx2.VkFormat;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ReferenceDecodeTest {
  static Stream<Arguments> cases() {
    var cases = Stream.<Arguments>builder();
    for (String crop : List.of("albedo", "normal", "cutout", "solids")) {
      for (String type : List.of("BC1", "BC1-opaque", "BC3", "BC4", "BC5")) {
        cases.add(Arguments.of("rgbcx", crop, type));
      }
      for (String type : List.of("BC1", "BC1-alpha", "BC2", "BC3", "BC4", "BC5", "BC4_S", "BC5_S")) {
        cases.add(Arguments.of("amd", crop, type));
      }
    }
    return cases.build();
  }

  @ParameterizedTest(name = "{0} {1} {2}")
  @MethodSource("cases")
  void decodedCodesMatchReference(String tool, String crop, String type) throws Exception {
    var stem = Bc7Fixtures.ROOT.resolve("bc").resolve(tool).resolve(crop + "-" + type);
    var surface = DdsFixture.read(Path.of(stem + ".dds"));
    int w = surface.width(), h = surface.height();
    boolean rgbcx = tool.equals("rgbcx");
    String family = type.substring(0, 3);
    assertEquals(family, BlockFormat.of(surface.format()).name());
    var decoded = BlockDecoder.decode(surface.format(), surface.blocks(), w, h);
    boolean signed = decoded.format().isSigned();
    assertEquals(type.endsWith("_S"), signed);
    int channels = decoded.format().channels();
    byte[] reference = rgbcx ? pngPlanes(stem, w, h) : ddsPixels(stem, w, h, signed);
    if (family.equals("BC1")) {
      var opaque = BlockDecoder.decode(VkFormat.BC1_RGB_UNORM_BLOCK, surface.blocks(), w, h);
      for (int i = 0; i < w * h; i++) {
        for (int c = 0; c < 3; c++) {
          int value = opaque.pixels().get(ValueLayout.JAVA_BYTE, 4L * i + c) & 255;
          assertEquals(reference[4 * i + c] & 255, value, rgbcx ? 0.0 : 1.0);
        }
        assertEquals(255, opaque.pixels().get(ValueLayout.JAVA_BYTE, 4L * i + 3) & 255);
      }
    }
    int[][] counts = new int[2][3];
    for (int i = 0; i < w * h; i++) {
      for (int c = 0; c < channels; c++) {
        int ours = decoded.pixels().get(ValueLayout.JAVA_BYTE, (long) i * channels + c);
        int theirs = reference[4 * i + c];
        if (!signed) {
          ours &= 255;
          theirs &= 255;
        }
        int difference = ours - theirs;
        boolean scalar = channels < 4 || (c == 3 && family.equals("BC3"));
        int tolerance = rgbcx && !scalar ? 0 : 1;
        if (Math.abs(difference) > tolerance) {
          fail(stem + " (" + i % w + "," + i / w + ") component " + c + ": Java " + ours + ", reference " + theirs);
        }
        counts[scalar ? 1 : 0][1 + difference]++;
      }
    }
    System.out.printf("D4 %s %s %s colour %d %d %d scalar %d %d %d%n", tool, crop, type,
        counts[0][0], counts[0][1], counts[0][2], counts[1][0], counts[1][1], counts[1][2]);
  }

  private static byte[] pngPlanes(Path stem, int w, int h) throws Exception {
    var rgb = ImageIO.read(Path.of(stem + ".png").toFile()).getRaster();
    var alpha = ImageIO.read(Path.of(stem + "_alpha.png").toFile()).getRaster();
    assertEquals(w, rgb.getWidth());
    assertEquals(h, rgb.getHeight());
    assertEquals(w, alpha.getWidth());
    assertEquals(h, alpha.getHeight());
    byte[] rgba = new byte[4 * w * h];
    for (int i = 0; i < w * h; i++) {
      for (int c = 0; c < 3; c++) {
        rgba[4 * i + c] = (byte) rgb.getSample(i % w, i / w, rgb.getNumBands() == 1 ? 0 : c);
      }
      rgba[4 * i + 3] = (byte) alpha.getSample(i % w, i / w, 0);
    }
    return rgba;
  }

  private static byte[] ddsPixels(Path stem, int w, int h, boolean signed) throws Exception {
    byte[] data = Files.readAllBytes(Path.of(stem + "-decoded.dds"));
    var b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    assertEquals(128 + 4 * w * h, data.length);
    assertEquals(0x20534444, b.getInt(0));
    assertEquals(124, b.getInt(4));
    assertEquals(h, b.getInt(12));
    assertEquals(w, b.getInt(16));
    assertEquals(32, b.getInt(76));
    assertEquals(signed ? 0x80000 : 0x41, b.getInt(80));
    assertEquals(0, b.getInt(84));
    assertEquals(32, b.getInt(88));
    byte[] rgba = new byte[4 * w * h];
    for (int c = 0; c < 4; c++) {
      int mask = b.getInt(92 + 4 * c);
      int shift = Integer.numberOfTrailingZeros(mask);
      assertEquals(255, mask >>> shift);
      for (int i = 0; i < w * h; i++) {
        rgba[4 * i + c] = (byte) (b.getInt(128 + 4 * i) >>> shift);
      }
    }
    return rgba;
  }
}
