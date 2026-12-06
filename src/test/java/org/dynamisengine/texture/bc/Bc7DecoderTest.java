package org.dynamisengine.texture.bc;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.MemorySegment;
import java.time.Duration;
import java.util.Arrays;
import java.util.Random;
import org.dynamisengine.texture.image.TextureFormatException;
import org.dynamisengine.texture.ktx2.VkFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class Bc7DecoderTest {
  @ParameterizedTest
  @ValueSource(strings = {"albedo", "cutout", "normal", "solids"})
  void matchesIndependentUnpackedPng(String name) throws Exception {
    var reference = Bc7Fixtures.reference(name);
    var blocks = Bc7Fixtures.dds(name, reference.width(), reference.height());
    var decoded = BlockDecoder.decode(VkFormat.BC7_UNORM_BLOCK, blocks, reference.width(), reference.height());
    assertEquals(-1, decoded.pixels().mismatch(reference.pixels()), name);
  }

  @ParameterizedTest
  @CsvSource({"0,5,4,83,247,9", "1,8,6,82,253,9", "2,9,5,99,255,21",
      "3,10,7,98,254,21", "4,8,5,81,255,9", "5,8,7,66,255,21",
      "6,7,7,65,254,4", "7,14,5,98,251,21"})
  void normativeFieldsForEveryMode(int mode, int endpointAt, int depth, int indexAt,
      int expanded, int weight) throws Exception {
    // Absolute offsets follow Khronos's mode bit-layout table. Set only R0 to all ones.
    // With zero p-bits replication gives, e.g., mode 7: 111110 -> 11111011 = 251.
    byte[] block = new byte[16];
    set(block, mode);
    for (int b = 0; b < depth; b++) {
      set(block, endpointAt + b);
    }
    if (mode == 4 || mode == 5) {
      set(block, mode + 1); // exchange red and alpha
    }
    if (mode == 4) {
      set(block, 7); // red uses secondary 3-bit indices, starting at bit 81
    }
    set(block, indexAt); // texel zero has index 1, all other indices are 0
    var pixels = BlockDecoder.decodeBlock(VkFormat.BC7_UNORM_BLOCK, MemorySegment.ofArray(block));
    int red = mode == 4 || mode == 5 ? 3 : 0;
    assertEquals(((64 - weight) * expanded + 32) / 64, pixels[red] & 255);
    assertEquals(expanded, pixels[4 + red] & 255); // partition zero puts texel 1 in subset 0
    assertEquals(mode < 4 ? 255 : 0, pixels[red == 3 ? 0 : 3] & 255);
  }

  private static void set(byte[] b, int bit) {
    b[bit / 8] |= (byte) (1 << (bit % 8));
  }

  @Test void absentModeIsTransparentBlack() throws Exception {
    byte[] bytes = new byte[16];
    Arrays.fill(bytes, 1, 16, (byte) 255);
    assertArrayEquals(new byte[64], BlockDecoder.decodeBlock(VkFormat.BC7_UNORM_BLOCK, MemorySegment.ofArray(bytes)));
  }

  @Test void boundedBlockMutationsAndExtents() {
    assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
      var random = new Random(42);
      for (int i = 0; i < 10_000; i++) {
        byte[] b = new byte[16];
        random.nextBytes(b);
        var input = MemorySegment.ofArray(b);
        if (i % 4 == 0) {
          int length = random.nextInt(16);
          assertThrows(TextureFormatException.class,
              () -> BlockDecoder.decodeBlock(VkFormat.BC7_UNORM_BLOCK, input.asSlice(0, length)));
        } else if (i % 4 == 1) {
          assertThrows(TextureFormatException.class,
              () -> BlockDecoder.decode(VkFormat.BC7_SRGB_BLOCK, input, 5 + random.nextInt(32768), 1));
        } else {
          assertEquals(64, BlockDecoder.decodeBlock(VkFormat.BC7_UNORM_BLOCK, input).length);
        }
      }
    });
  }
}
