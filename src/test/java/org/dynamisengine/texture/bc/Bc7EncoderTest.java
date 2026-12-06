package org.dynamisengine.texture.bc;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.ktx2.VkFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class Bc7EncoderTest {
  static final List<String> CROPS = List.of("albedo", "cutout", "normal");
  static final String[][] HASH = {
      {"562d98684ac369f495af62cf4bf44e9bb274d30b88899dc6c095134eac8b7c3a",
          "4928e04cb21b20ae03a2f318b9f5587b114503e54aa1ff745fa7929620d2ea4f",
          "117da78acd006a3ad29d46a63a5007fa92a456d2692385fddfc82e79840b5e5f"},
      {"5d0350ec0f2848fcf5ca6feeb628b0aaf1f996a51b67af715b03c951883f878c",
          "7c1eef2c513c963be9732ac5a07047d63632e7bd2a7bd10ba7d85497bd951f24",
          "b802bc1ec9ea00a46c37a86bbf5ccedbf9b6484a10caf12b2df8b23989a4293f"},
      {"dbd77e9e474749c379339145c3e2580042b10633c383c4a51da2aeb342aed2da",
          "bc021e49f87b08faf6ba10898a8b801d54c4342ce7eb3a4db19f97249009b2a6",
          "d96f3b77d024467d37795e4be6a62dc5185a22e9bd93db337aab8395921654e1"}
  };
  static final double[][] FLOOR = {
      {52.255024, 44.021398, 48.799270},
      {52.656727, 44.458995, 49.086406},
      {52.756056, 44.726156, 49.390098}
  };

  @ParameterizedTest
  @EnumSource(BlockQuality.class)
  void qualityRegressionAlphaAndModeHistogram(BlockQuality quality) throws Exception {
    int[] histogram = new int[8];
    var regressionChecks = new java.util.ArrayList<org.junit.jupiter.api.function.Executable>();
    for (String name : List.of("albedo", "cutout", "normal", "synthetic", "binary")) {
      Image input = switch (name) {
        case "synthetic" -> Bc7Fixtures.synthetic();
        case "binary" -> syntheticAlpha();
        default -> Bc7Fixtures.crop(name);
      };
      var blocks = BlockEncoder.encode(input, BlockFormat.BC7, new BlockSettings(quality, 1));
      var parallel = BlockEncoder.encode(input, BlockFormat.BC7, new BlockSettings(quality, 8));
      assertEquals(-1, parallel.mismatch(blocks), name);
      var format = BlockEncoder.vkFormat(BlockFormat.BC7, input, AlphaPolicy.PRESERVE);
      var decoded = BlockDecoder.decode(format, blocks, input.width(), input.height());
      for (long at = 0; at < blocks.byteSize(); at += 16) {
        int mode = Integer.numberOfTrailingZeros(blocks.get(Bc7Fixtures.BYTE, at) & 255);
        histogram[mode]++;
      }
      checkAlpha(input, decoded);
      if (CROPS.contains(name)) {
        double psnr = Bc7Fixtures.psnr(input, decoded);
        String sha = Bc7Fixtures.sha(blocks);
        int row = quality.ordinal();
        int col = CROPS.indexOf(name);
        System.out.printf(Locale.ROOT, "%s %s %.6f %s%n", quality, name, psnr, sha);
        assertTrue(psnr >= FLOOR[row][col] - 0.01);
        regressionChecks.add(() -> assertEquals(HASH[row][col], sha, name));
      }
    }
    assertAll(regressionChecks);
    System.out.println(quality + " modes " + Arrays.toString(histogram));
    if (quality == BlockQuality.BEST) {
      assertTrue(Arrays.stream(histogram).allMatch(count -> count > 0));
    }
  }

  @ParameterizedTest
  @EnumSource(BlockQuality.class)
  void unusedAlphaBoundsAndRejectsNonopaqueInput(BlockQuality quality) throws Exception {
    byte[] rgba = new byte[13 * 9 * 4];
    new Random(42).nextBytes(rgba);
    for (int i = 3; i < rgba.length; i += 4) {
      rgba[i] = (byte) 255;
    }
    var image = Bc7Fixtures.image(13, 9, rgba);
    var policy = new BlockSettings(quality, AlphaPolicy.NONE, 8);
    var blocks = BlockEncoder.encode(image, BlockFormat.BC7, policy);
    var format = BlockEncoder.vkFormat(BlockFormat.BC7, image, policy.alphaPolicy());
    var decoded = BlockDecoder.decode(format, blocks, 13, 9);
    for (int i = 3; i < rgba.length; i += 4) {
      assertTrue((decoded.pixels().get(Bc7Fixtures.BYTE, i) & 255) >= 254);
    }
    rgba[rgba.length - 1] = (byte) 254;
    assertThrows(IllegalArgumentException.class, () -> BlockEncoder.encode(image, BlockFormat.BC7, policy));
  }

  @Test void interiorPaletteReconstructsNarrowColorCluster() throws Exception {
    // Native fern block 32 is lossless. Its green and blue are between the mode-4 endpoint
    // grid positions. Red takes just two values and alpha is exactly zero.
    byte[] source = new byte[64];
    for (int i = 0; i < 16; i++) {
      source[4 * i] = (byte) (i == 4 || i == 8 || i == 12 ? 78 : 77);
      source[4 * i + 1] = 98;
      source[4 * i + 2] = 45;
    }
    var blocks = BlockEncoder.encode(Bc7Fixtures.image(4, 4, source), BlockFormat.BC7,
        new BlockSettings(BlockQuality.BEST, 1));
    assertArrayEquals(source, BlockDecoder.decodeBlock(VkFormat.BC7_UNORM_BLOCK, blocks));
  }

  private static Image syntheticAlpha() {
    byte[] bytes = new byte[32 * 32 * 4];
    var random = new Random(142);
    random.nextBytes(bytes);
    for (int i = 0; i < bytes.length / 4; i++) {
      bytes[4 * i + 3] = (byte) (i / 128 % 2 == 0 || random.nextBoolean() ? 255 : 0);
    }
    return Bc7Fixtures.image(32, 32, bytes);
  }

  private static void checkAlpha(Image input, Image decoded) {
    for (int y = 0; y < input.height(); y += 4) {
      for (int x = 0; x < input.width(); x += 4) {
        boolean binary = true;
        for (int dy = y; dy < Math.min(y + 4, input.height()); dy++) {
          for (int dx = x; dx < Math.min(x + 4, input.width()); dx++) {
            int a = input.pixels().get(Bc7Fixtures.BYTE, dy * input.rowStride() + dx * 4L + 3) & 255;
            binary &= a == 0 || a == 255;
          }
        }
        if (binary) {
          for (int dy = y; dy < Math.min(y + 4, input.height()); dy++) {
            for (int dx = x; dx < Math.min(x + 4, input.width()); dx++) {
              long at = dy * input.rowStride() + dx * 4L + 3;
              assertEquals(input.pixels().get(Bc7Fixtures.BYTE, at),
                  decoded.pixels().get(Bc7Fixtures.BYTE, dy * decoded.rowStride() + dx * 4L + 3));
            }
          }
        }
      }
    }
  }

  @Test void everySolidColorMatchesOrBeatsReference() throws Exception {
    var oracle = Bc7Fixtures.reference("solids");
    byte[] source = new byte[480 * 500 * 4];
    for (int y = 0; y < 500; y++) {
      for (int x = 0; x < 480; x++) {
        int block = y / 4 * 120 + x / 4;
        int i = (480 * y + x) * 4;
        if (block < 14739) {
          int rgb = block / 3;
          for (int c = 2; c >= 0; c--) {
            source[i + c] = (byte) Math.round((rgb % 17) * 255 / 16.0);
            rgb /= 17;
          }
          source[i + 3] = (byte) (block % 3 == 2 ? 255 : 128 * (block % 3));
        } else {
          Arrays.fill(source, i, i + 3, (byte) Math.min(255, block - 14739));
          source[i + 3] = (byte) 255;
        }
      }
    }
    var blocks = BlockEncoder.encode(Bc7Fixtures.image(480, 500, source), BlockFormat.BC7,
        new BlockSettings(BlockQuality.BEST, 8));
    var ours = BlockDecoder.decode(VkFormat.BC7_SRGB_BLOCK, blocks, 480, 500);
    for (int i = 0; i < source.length; i += 4) {
      int ourMax = 0;
      int refMax = 0;
      for (int c = 0; c < 4; c++) {
        int sample = source[i + c] & 255;
        ourMax = Math.max(ourMax,
            Math.abs(sample - (ours.pixels().get(Bc7Fixtures.BYTE, i + c) & 255)));
        refMax = Math.max(refMax,
            Math.abs(sample - (oracle.pixels().get(Bc7Fixtures.BYTE, i + c) & 255)));
      }
      assertTrue(ourMax <= refMax);
    }
  }

  @ParameterizedTest
  @CsvSource({"1,1", "3,5", "5,3", "6,6"})
  void partialBlocksIgnorePadding(int width, int height) throws Exception {
    byte[] packed = new byte[width * height * 4];
    new Random(42).nextBytes(packed);
    int stride = 4 * width + 16;
    byte[] padded = new byte[stride * height];
    Arrays.fill(padded, (byte) 0xff);
    for (int y = 0; y < height; y++) {
      System.arraycopy(packed, 4 * width * y, padded, stride * y, 4 * width);
    }
    Image other = new Image(width, height, PixelFormat.RGBA8_UNORM, ColorSpace.SRGB, stride,
        MemorySegment.ofArray(padded));
    for (var q : BlockQuality.values()) {
      var settings = new BlockSettings(q, 1);
      var a = BlockEncoder.encode(Bc7Fixtures.image(width, height, packed), BlockFormat.BC7, settings);
      assertEquals(-1, a.mismatch(BlockEncoder.encode(other, BlockFormat.BC7, settings)));
      var decoded = BlockDecoder.decode(VkFormat.BC7_SRGB_BLOCK, a, width, height);
      assertEquals((long) width * height * 4, decoded.pixels().byteSize());
    }
  }

  @Test void formatFollowsStoredTransferAndRequiresRgba8() {
    var r = new Image(1, 1, PixelFormat.R8_UNORM, ColorSpace.LINEAR, 1,
        MemorySegment.ofArray(new byte[1]));
    assertThrows(IllegalArgumentException.class, () -> BlockEncoder.encode(r, BlockFormat.BC7, BlockSettings.defaults()));
  }
}
