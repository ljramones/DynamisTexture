package org.dynamisengine.texture.bc;

import static org.dynamisengine.texture.ktx2.VkFormat.*;
import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.Random;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.TextureFormatException;
import org.dynamisengine.texture.ktx2.VkFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class BlockDecoderTest {
  private static MemorySegment block(long... words) {
    var buffer = ByteBuffer.allocate(words.length * 8).order(ByteOrder.LITTLE_ENDIAN);
    for (long word : words) {
      buffer.putLong(word);
    }
    return MemorySegment.ofArray(buffer.array());
  }

  private static long colour(int c0, int c1) {
    return 0xe4e4e4e400000000L | ((long) c1 << 16) | c0; // each row selects 0, 1, 2, 3
  }

  private static long plane(int a, int b) {
    long bits = (a & 255) | ((b & 255L) << 8);
    for (int i = 0; i < 16; i++) {
      bits |= (long) (i % 8) << (16 + 3 * i);
    }
    return bits;
  }

  @Test void bc1PaletteOrderPunchThroughAndNearestThirds() throws Exception {
    for (var f : new VkFormat[]{BC1_RGB_UNORM_BLOCK, BC1_RGB_SRGB_BLOCK, BC1_RGBA_UNORM_BLOCK, BC1_RGBA_SRGB_BLOCK}) {
      // Red code 3 expands to 24; green code 1 expands to 4. Rounded 4/3 and 8/3 give 1 and 3.
      byte[] four = BlockDecoder.decodeBlock(f, block(colour(3 << 11, 1 << 5)));
      assertRow(four, new int[][]{{24, 0, 0, 255}, {0, 4, 0, 255}, {16, 1, 0, 255}, {8, 3, 0, 255}});
      // Red code 4 expands to 33. Its three-colour midpoint truncates 33/2 to 16.
      byte[] three = BlockDecoder.decodeBlock(f, block(colour(0, 4 << 11)));
      int alpha = f == BC1_RGB_UNORM_BLOCK || f == BC1_RGB_SRGB_BLOCK ? 255 : 0;
      assertRow(three, new int[][]{{0, 0, 0, 255}, {33, 0, 0, 255}, {16, 0, 0, 255}, {0, 0, 0, alpha}});
      var level = BlockDecoder.decode(f, block(colour(0, 0)), 3, 2);
      assertEquals(f.isSrgb() ? ColorSpace.SRGB : ColorSpace.LINEAR, level.colorSpace());
      assertEquals(24, level.pixels().byteSize());
    }
  }

  private static void assertRow(byte[] actual, int[][] expected) {
    for (int i = 0; i < 16; i++) {
      for (int c = 0; c < 4; c++) {
        assertEquals(expected[i % 4][c], actual[4 * i + c] & 255);
      }
    }
  }

  @Test void bc2NibblesAndBc3AlphaComposeWithUnconditionalFourColour() throws Exception {
    long colours = colour(0, 0xf800); // reversed endpoints: R = 0, 255, 85, 170 even when c0 <= c1
    var bc2 = BlockDecoder.decodeBlock(BC2_SRGB_BLOCK, block(0xfedcba9876543210L, colours));
    var bc3 = BlockDecoder.decodeBlock(BC3_UNORM_BLOCK, block(plane(0, 200), colours));
    int[] red = {0, 255, 85, 170};
    int[] alpha = {0, 200, 40, 80, 120, 160, 0, 255}; // 1/5 through 4/5 of 200
    for (int i = 0; i < 16; i++) {
      assertEquals(17 * i, bc2[4 * i + 3] & 255);
      assertEquals(alpha[i % 8], bc3[4 * i + 3] & 255);
      assertEquals(red[i % 4], bc2[4 * i] & 255);
      assertEquals(red[i % 4], bc3[4 * i] & 255);
    }
  }

  @Test void scalarPalettesSignedComparisonAndRgOrder() throws Exception {
    // 250 to 0 in sevenths rounds 1500/7 to 214, 1250/7 to 179, etc.
    scalar(BC4_UNORM_BLOCK, 250, 0, 250, 0, 214, 179, 143, 107, 71, 36);
    scalar(BC4_UNORM_BLOCK, 0, 200, 0, 200, 40, 80, 120, 160, 0, 255);
    // -128 represents -127. From 0 to -127 in sevenths: -18.14, -36.29, ..., -108.86.
    scalar(BC4_SNORM_BLOCK, 0, -128, 0, -127, -18, -36, -54, -73, -91, -109);
    scalar(BC4_SNORM_BLOCK, -128, 3, -127, 3, -101, -75, -49, -23, -127, 127);
    // The raw signed endpoints decide the branch before converting both to -1.0.
    scalar(BC4_SNORM_BLOCK, -127, -128, -127, -127, -127, -127, -127, -127, -127, -127);
    for (boolean signed : new boolean[]{true, false}) {
      long x = plane(0, 100), y = plane(90, 20);
      var rg = BlockDecoder.decodeBlock(signed ? BC5_SNORM_BLOCK : BC5_UNORM_BLOCK, block(x, y));
      int[] r = {0, 100, 20, 40, 60, 80, signed ? -127 : 0, signed ? 127 : 255};
      int[] g = {90, 20, 80, 70, 60, 50, 40, 30};
      for (int i = 0; i < 16; i++) {
        assertEquals((byte) r[i % 8], rg[2 * i]);
        assertEquals((byte) g[i % 8], rg[2 * i + 1]);
      }
    }
  }

  private static void scalar(VkFormat format, int a, int b, int... expected) throws Exception {
    byte[] actual = BlockDecoder.decodeBlock(format, block(plane(a, b)));
    for (int i = 0; i < 16; i++) {
      assertEquals((byte) expected[i % 8], actual[i]);
    }
  }

  @ParameterizedTest
  @EnumSource(value = VkFormat.class, names = "BC[1-57]_.*", mode = EnumSource.Mode.MATCH_ALL)
  void arbitraryBlocksAndInvalidLengths(VkFormat format) {
    assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
      var random = new Random(42);
      byte[] raw = new byte[format.blockBytes()];
      var tile = MemorySegment.ofArray(raw);
      for (int i = 0; i < 100_000; i++) {
        random.nextBytes(raw);
        BlockDecoder.decodeBlock(format, tile);
      }
      for (int bytes : new int[]{0, raw.length - 1, raw.length + 1, 2 * raw.length}) {
        var wrong = MemorySegment.ofArray(new byte[bytes]);
        assertThrows(TextureFormatException.class, () -> BlockDecoder.decode(format, wrong, 4, 4));
        assertThrows(TextureFormatException.class, () -> BlockDecoder.decodeBlock(format, wrong));
      }
      assertThrows(TextureFormatException.class, () -> BlockDecoder.decode(format, tile, 0, 1));
      assertThrows(TextureFormatException.class, () -> BlockDecoder.decode(format, tile, Integer.MAX_VALUE, 4));
      var partial = BlockDecoder.decode(format, tile, 1, 1);
      assertEquals(BlockDecoder.decodeBlock(format, tile)[0], partial.pixels().get(ValueLayout.JAVA_BYTE, 0));
    });
  }
}
