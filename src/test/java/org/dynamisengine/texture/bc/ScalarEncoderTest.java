package org.dynamisengine.texture.bc;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.Arrays;
import java.util.Random;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.junit.jupiter.api.Test;

class ScalarEncoderTest {
  private static final ValueLayout.OfLong LE =
      ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final BlockSettings BEST = new BlockSettings(BlockQuality.BEST, AlphaPolicy.NONE, 1);

  static int[] palette(int rawA, int rawB, boolean signed) {
    int a = signed ? Math.max(-127, (byte) rawA) : rawA;
    int b = signed ? Math.max(-127, (byte) rawB) : rawB;
    boolean eight = signed ? (byte) rawA > (byte) rawB : rawA > rawB;
    int[] p = {35 * a, 35 * b, 0, 0, 0, 0, signed ? -4445 : 0, signed ? 4445 : 8925};
    int d = eight ? 7 : 5;
    for (int k = 1; k < d; k++) {
      p[1 + k] = (35 * (d - k) * a + 35 * k * b) / d;
    }
    return p;
  }

  static int error(byte[] texels, long block, boolean signed) {
    int[] p = palette((int) block & 255, (int) (block >>> 8) & 255, signed);
    int sse = 0;
    for (int i = 0; i < 16; i++) {
      int value = signed ? Math.max(-127, texels[i]) : texels[i] & 255;
      int delta = 35 * value - p[(int) ((block >>> (16 + 3 * i)) & 7)];
      sse += delta * delta;
    }
    return sse;
  }

  // For every raw endpoint pair independently find the closest selector to each source code.
  // Each row is contiguous so adding sixteen rows scores all pairs without per-block allocation.
  static int[][] oracle(boolean signed) {
    int[][] costs = new int[256][65536];
    for (int pair = 0; pair < 65536; pair++) {
      int[] p = palette(pair & 255, pair >>> 8, signed);
      for (int code = 0; code < 256; code++) {
        int x = 35 * (signed ? Math.max(-127, (byte) code) : code);
        int min = Integer.MAX_VALUE;
        for (int y : p) {
          min = Math.min(min, (x - y) * (x - y));
        }
        costs[code][pair] = min;
      }
    }
    return costs;
  }

  static int optimum(byte[] block, int[][] costs, int[] sums) {
    Arrays.fill(sums, 0);
    for (byte value : block) {
      int[] row = costs[value & 255];
      for (int i = 0; i < sums.length; i++) {
        sums[i] += row[i];
      }
    }
    return Arrays.stream(sums).min().orElseThrow();
  }

  static byte[][] blocks() throws Exception {
    var random = new Random(42);
    var crops = new Image[]{Bc7Fixtures.crop("albedo"), Bc7Fixtures.crop("normal"),
        Bc7Fixtures.crop("cutout")};
    byte[][] blocks = new byte[1024][16];
    for (int n = 0; n < blocks.length; n++) {
      var values = blocks[n];
      random.nextBytes(values);
      switch (n % 6) {
        case 0 -> Arrays.fill(values, (byte) n);
        case 1 -> {
          byte a = values[0], b = values[1];
          for (int i = 0; i < 16; i++) {
            values[i] = random.nextBoolean() ? a : b;
          }
        }
        case 2, 3 -> {
          var image = crops[n % 3 == 2 ? (n / 6) % 3 : (n / 6 + 1) % 3];
          int x = 4 * random.nextInt(image.width() / 4);
          int y = 4 * random.nextInt(image.height() / 4);
          for (int i = 0; i < 16; i++) {
            values[i] = image.pixels().get(ValueLayout.JAVA_BYTE,
                (long) (y + i / 4) * image.rowStride() + 4L * (x + i % 4) + n % 4);
          }
        }
        case 4 -> {
          values[0] = 0;
          values[1] = -1;
          values[2] = -128;
          values[3] = 127;
        }
        default -> { /* independent uniform samples */ }
      }
    }
    return blocks;
  }

  @Test void bestMatchesAllEndpointPairsFor1024BlocksOfEachSign() {
    assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
      byte[][] blocks = blocks();
      int[] sums = new int[65536];
      for (boolean signed : new boolean[]{false, true}) {
        int[][] costs = oracle(signed);
        for (int n = 0; n < blocks.length; n++) {
          var format = signed ? PixelFormat.R8_SNORM : PixelFormat.R8_UNORM;
          var image = new Image(4, 4, format, ColorSpace.LINEAR, 4, MemorySegment.ofArray(blocks[n]));
          long block = BlockEncoder.encode(image, BlockFormat.BC4, BEST).get(LE, 0);
          if (signed) {
            assertNotEquals((byte) -128, (byte) block);
            assertNotEquals((byte) -128, (byte) (block >>> 8));
          }
          assertEquals(optimum(blocks[n], costs, sums), error(blocks[n], block, signed),
              "block " + n + " signed=" + signed);
        }
      }
    });
  }

  @Test void partialLevelsIgnorePaddingAndWorkerCount() throws Exception {
    for (var layout : new PixelFormat[]{PixelFormat.R8_UNORM, PixelFormat.R8_SNORM,
        PixelFormat.RG8_UNORM, PixelFormat.RG8_SNORM}) {
      var format = layout.channels() == 1 ? BlockFormat.BC4 : BlockFormat.BC5;
      for (int[] size : new int[][]{{1, 1}, {3, 5}, {5, 3}, {6, 6}}) {
        int w = size[0], h = size[1], row = w * layout.channels();
        byte[] tight = new byte[row * h];
        new Random(42).nextBytes(tight);
        byte[] padded = new byte[(row + 7) * h];
        Arrays.fill(padded, (byte) 127);
        for (int y = 0; y < h; y++) {
          System.arraycopy(tight, y * row, padded, y * (row + 7), row);
        }
        var a = new Image(w, h, layout, ColorSpace.LINEAR, row, MemorySegment.ofArray(tight));
        var b = new Image(w, h, layout, ColorSpace.LINEAR, row + 7, MemorySegment.ofArray(padded));
        for (var quality : BlockQuality.values()) {
          var one = new BlockSettings(quality, AlphaPolicy.NONE, 1);
          var eight = new BlockSettings(quality, AlphaPolicy.PRESERVE, 8);
          var baseline = BlockEncoder.encode(a, format, one);
          assertEquals(-1L, baseline.mismatch(BlockEncoder.encode(b, format, eight)));
          var vk = BlockEncoder.vkFormat(format, a, AlphaPolicy.NONE);
          assertEquals(tight.length, BlockDecoder.decode(vk, baseline, w, h).pixels().byteSize());
        }
      }
    }
  }
}
