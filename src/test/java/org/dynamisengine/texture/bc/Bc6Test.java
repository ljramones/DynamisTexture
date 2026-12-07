package org.dynamisengine.texture.bc;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;
import org.dynamisengine.texture.image.*;
import org.dynamisengine.texture.ktx2.VkFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class Bc6Test {
  private static final VkFormat UF = VkFormat.BC6H_UFLOAT_BLOCK;
  private static final VkFormat SF = VkFormat.BC6H_SFLOAT_BLOCK;

  private static void put(byte[] data, int start, int count, int value) {
    for (int i = 0; i < count; i++) {
      data[(start + i) / 8] |= (byte) (((value >>> i) & 1) << ((start + i) % 8));
    }
  }

  private static int half(byte[] tile, int pixel, int channel) {
    return ByteBuffer.wrap(tile).order(ByteOrder.LITTLE_ENDIAN).getShort(pixel * 8 + 2 * channel) & 65535;
  }

  @Test void matchesExternalDecoderForEveryModeAndSign() throws Exception {
    var path = java.nio.file.Path.of("src/test/resources/fixtures/bc/bc6h-reference.tsv");
    int cases = 0;
    for (String row : java.nio.file.Files.readAllLines(path)) {
      if (row.startsWith("#")) continue;
      String[] fields = row.split("\\t");
      var hex = HexFormat.of();
      var raw = MemorySegment.ofArray(hex.parseHex(fields[3]));
      byte[] actual = BlockDecoder.decodeBlock(fields[0].equals("uf") ? UF : SF, raw);
      assertArrayEquals(hex.parseHex(fields[4]), actual, fields[0] + " tag " + fields[1]);
      cases++;
    }
    assertEquals(36, cases);
  }

  @Test void handBuiltModesAndPartitionFixups() throws Exception {
    int[] tags = {0, 1, 2, 6, 10, 14, 18, 22, 26, 30, 3, 7, 11, 15};
    int[] widths = {10, 7, 11, 11, 11, 9, 8, 8, 8, 6, 10, 11, 12, 16};
    for (int i = 0; i < tags.length; i++) {
      byte[] raw = new byte[16];
      raw[0] = (byte) tags[i];
      put(raw, 5, 1, 1);  // R0 = 1
      put(raw, 35, 1, 1); // R1 absolute or delta = 1
      boolean two = i < 10, transformed = tags[i] != 30 && tags[i] != 3;
      put(raw, two ? 84 : 68, two ? 3 : 4, two ? 7 : 15); // pixel 1 selects endpoint 1
      for (var format : new VkFormat[]{UF, SF}) {
        byte[] tile = BlockDecoder.decodeBlock(format, MemorySegment.ofArray(raw));
        assertEquals(reference(1, widths[i], format == SF), half(tile, 0, 0));
        assertEquals(reference(transformed ? 2 : 1, widths[i], format == SF), half(tile, 1, 0));
        if (two) assertEquals(reference(transformed ? 1 : 0, widths[i], format == SF), half(tile, 3, 0));
        for (int n = 0; n < 16; n++) {
          assertEquals(0, half(tile, n, 1));
          assertEquals(0, half(tile, n, 2));
          assertEquals(0x3c00, half(tile, n, 3));
        }
      }
    }
  }

  private static int reference(int q, int bits, boolean signed) {
    if (q == 0) return 0;
    int expanded = bits == 16 ? q : (2 * q + 1) * (32768 >> bits);
    // 16-bit modes skip endpoint expansion.
    return expanded * 31 / (signed ? 32 : 64);
  }

  @Test void blueDeltaBitAndSignedFinishFollowDirect3d() throws Exception {
    byte[] tag10 = new byte[16];
    tag10[0] = 10;
    put(tag10, 40, 1, 1); // B2's sign bit gives delta -16; pixel 3 selects subset 1.
    assertEquals(31503, half(BlockDecoder.decodeBlock(UF, MemorySegment.ofArray(tag10)), 3, 2));
    assertEquals(0x81ff, half(BlockDecoder.decodeBlock(SF, MemorySegment.ofArray(tag10)), 3, 2));
    byte[] tag15 = new byte[16];
    tag15[0] = 15;
    put(tag15, 39, 1, 1); // R0[15] is the lowest bit of the reversed six-bit field.
    assertEquals(0xfc00, half(BlockDecoder.decodeBlock(SF, MemorySegment.ofArray(tag15)), 0, 0));
    put(tag15, 5, 10, 1023);
    put(tag15, 39, 6, 63);
    assertEquals(0, half(BlockDecoder.decodeBlock(SF, MemorySegment.ofArray(tag15)), 0, 0));
  }

  @Test void negativeDeltaWrapsAtBasePrecisionAndReservedTagsReturnBlack() throws Exception {
    byte[] raw = new byte[16];
    put(raw, 35, 5, 31); // mode 0: R0 = 0, delta = -1
    put(raw, 84, 3, 7);
    assertEquals(0x7bff, half(BlockDecoder.decodeBlock(UF, MemorySegment.ofArray(raw)), 1, 0));
    assertEquals(0x805d, half(BlockDecoder.decodeBlock(SF, MemorySegment.ofArray(raw)), 1, 0));
    for (int tag : new int[]{19, 23, 27, 31}) {
      java.util.Arrays.fill(raw, (byte) 0xff);
      raw[0] = (byte) (0xe0 | tag);
      for (var format : new VkFormat[]{UF, SF}) {
        byte[] tile = BlockDecoder.decodeBlock(format, MemorySegment.ofArray(raw));
        for (int n = 0; n < 16; n++) for (int c = 0; c < 4; c++) {
          assertEquals(c == 3 ? 0x3c00 : 0, half(tile, n, c));
        }
      }
    }
  }

  @ParameterizedTest @ValueSource(booleans = {false, true})
  void hundredThousandSeededBlocks(boolean signed) throws Exception {
    byte[] blocks = new byte[16 * 100_000];
    new Random(0x4449524543543344L).nextBytes(blocks);
    var image = BlockDecoder.decode(signed ? SF : UF, MemorySegment.ofArray(blocks), 1600, 1000);
    var digest = MessageDigest.getInstance("SHA-256");
    digest.update(image.pixels().asByteBuffer());
    assertEquals(signed ? "8efcd972f531f95b4025f794612fe0f96b21d1b87caa24a59f44ca211f2c54a6"
        : "2df83f60a08ebcc8fac98f5cebb54409a6877dd6e338d6cb686b6764fa282dae",
        HexFormat.of().formatHex(digest.digest()));
  }

  @Test void clampsUnsignedIgnoresFiniteAlphaAndRejectsNonfiniteInput() throws Exception {
    byte[] bytes = new byte[128];
    var data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    for (int i = 0; i < 16; i++) {
      data.putShort(8*i, (short) 0x8000);
      data.putShort(8*i+2, (short) 0xfbff);
      data.putShort(8*i+6, (short) 0x3c00);
    }
    var image = new Image(4, 4, PixelFormat.RGBA16_SFLOAT, ColorSpace.LINEAR, 32, MemorySegment.ofArray(bytes));
    var settings = new BlockSettings(BlockQuality.BEST, 1);
    var blocks = BlockEncoder.encode(image, BlockFormat.BC6H_UFLOAT, settings);
    byte[] tile = BlockDecoder.decodeBlock(UF, blocks);
    for (int i = 0; i < 16; i++) for (int c = 0; c < 3; c++) assertEquals(0, half(tile, i, c));
    data.putShort(6, (short) 0xfbff);
    assertEquals(-1, blocks.mismatch(BlockEncoder.encode(image, BlockFormat.BC6H_UFLOAT, settings)));
    data.putShort(6, (short) 0x7e00);
    assertThrows(IllegalArgumentException.class, () -> BlockEncoder.encode(image, BlockFormat.BC6H_SFLOAT, settings));
  }

  @ParameterizedTest @ValueSource(booleans = {false, true})
  void partialEdgesWorkers(boolean signed) throws Exception {
    for (int[] size : new int[][]{{1,1},{5,3},{13,7},{19,37}}) {
      int w = size[0], h = size[1], stride = 8*w+5;
      byte[] bytes = new byte[h*stride];
      var data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
      var random = new Random(921);
      for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
        for (int c = 0; c < 4; c++) data.putShort(y*stride+8*x+2*c,
            Float.floatToFloat16((random.nextFloat() - .5f)*1000));
      }
      var image = new Image(w, h, PixelFormat.RGBA16_SFLOAT, ColorSpace.LINEAR, stride, MemorySegment.ofArray(bytes));
      var family = signed ? BlockFormat.BC6H_SFLOAT : BlockFormat.BC6H_UFLOAT;
      for (var quality : BlockQuality.values()) {
        var reference = BlockEncoder.encode(image, family, new BlockSettings(quality, 1));
        for (int workers : new int[]{2, 8}) {
          assertEquals(-1, reference.mismatch(BlockEncoder.encode(image, family, new BlockSettings(quality, workers))));
        }
        var decoded = BlockDecoder.decode(signed ? SF : UF, reference, w, h);
        assertEquals(PixelFormat.RGBA16_SFLOAT, decoded.format());
        assertEquals(w * 8L, decoded.rowStride());
        assertEquals(0x3c, decoded.pixels().get(ValueLayout.JAVA_BYTE, 7));
        Images.requireFinite(decoded);
      }
    }
  }
}
