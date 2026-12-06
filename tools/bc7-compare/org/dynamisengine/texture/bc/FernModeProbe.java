package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Diagnostic in the encoder package, compiled only into the comparison tool's class path. */
public final class FernModeProbe {
  public static void measure(byte[] source, byte[] reference) throws Exception {
    var search = new BlockSearch(new BlockSettings(BlockQuality.BEST, 1));
    int[][] pixels = new int[16][4];
    long[][] totals = new long[8][9];
    byte[] trial = new byte[16];
    var block = MemorySegment.ofArray(trial);
    var refs = MemorySegment.ofArray(reference);
    for (int b = 0; b < reference.length / 16; b++) {
      int mode = Integer.numberOfTrailingZeros(reference[b * 16] & 255);
      if (mode != 4 && mode != 5 && mode != 7) {
        continue;
      }
      long[] row = totals[mode];
      row[0]++;
      for (int i = 0; i < 16; i++) {
        int pixel = (4 * (b / 512) + i / 4) * 2048 + 4 * (b % 512) + i % 4;
        for (int c = 0; c < 4; c++) {
          pixels[i][c] = source[4 * pixel + c] & 255;
        }
      }
      byte[] external = BlockDecoder.decodeBlock(VkFormat.BC7_UNORM_BLOCK, refs.asSlice(16L * b, 16));
      int refError = squared(pixels, external, false);
      row[1] += refError;
      row[2] += squared(pixels, external, true) == Integer.MAX_VALUE ? 1 : 0;
      int fitted = search.encodeModes(pixels, 65535, block, 0, mode, mode);
      if (fitted == Integer.MAX_VALUE) {
        row[3]++;
        continue;
      }
      if (squared(pixels, BlockDecoder.decodeBlock(VkFormat.BC7_UNORM_BLOCK, block), true) != fitted) {
        throw new AssertionError("packed error disagrees with fitted error in block " + b);
      }
      row[4] += fitted;
      if (fitted <= refError) {
        continue;
      }
      if (row[5] < 3 && Boolean.getBoolean("dynamis.texture.oracle.examples")) {
        System.err.println("block " + b + " mode " + mode + " ref " + refError + " java " + fitted
            + " source " + Arrays.deepToString(pixels) + " ref block "
            + java.util.HexFormat.of().formatHex(reference, b * 16, b * 16 + 16)
            + " java block " + java.util.HexFormat.of().formatHex(trial));
      }
      row[5]++;
      row[6] += fitted - refError;
      // Independent small oracle: leave indices, p-bits, rotation and partition unchanged.
      // Perturb one quantized endpoint field by one step, then decode and score the actual bytes.
      int fields = mode == 7 ? 4 : 2;
      int start = mode == 7 ? 14 : 8;
      int best = fitted;
      for (int c = 0; c < 4; c++) {
        int precision = c == 3 ? Bc7Format.ALPHA_BITS[mode] : Bc7Format.RGB_BITS[mode];
        for (int e = 0; e < fields; e++) {
          int original = field(trial, start, precision);
          for (int delta : new int[]{-1, 1}) {
            int q = original + delta;
            if (q >= 0 && q < (1 << precision)) {
              set(trial, start, precision, q);
              best = Math.min(best, squared(pixels, BlockDecoder.decodeBlock(VkFormat.BC7_UNORM_BLOCK, block), true));
            }
          }
          set(trial, start, precision, original);
          start += precision;
        }
      }
      row[7] += best < fitted ? 1 : 0;
      row[8] += fitted - best;
    }
    System.out.println("mode,blocks,reference_sse,reference_alpha_changed,infeasible,"
        + "java_sse,java_worse_blocks,excess_sse,neighbor_improved_blocks,neighbor_sse_saved");
    for (int mode : new int[]{4, 5, 7}) {
      System.out.println(mode + "," + Arrays.toString(totals[mode]).replaceAll("[\\[\\] ]", ""));
    }
  }

  private static int squared(int[][] src, byte[] pixels, boolean exactAlpha) {
    int sse = 0;
    for (int i = 0; i < 16; i++) {
      for (int c = 0; c < 4; c++) {
        int d = src[i][c] - (pixels[4 * i + c] & 255);
        if (exactAlpha && c == 3 && d != 0) {
          return Integer.MAX_VALUE;
        }
        sse += d * d;
      }
    }
    return sse;
  }

  private static int field(byte[] block, int at, int width) {
    int code = 0;
    for (int i = 0; i < width; i++) {
      code |= ((block[(at + i) / 8] >>> ((at + i) % 8)) & 1) << i;
    }
    return code;
  }

  private static void set(byte[] block, int at, int width, int value) {
    for (int i = 0; i < width; i++) {
      int mask = 1 << ((at + i) % 8);
      int p = (at + i) / 8;
      block[p] = (byte) ((block[p] & ~mask) | (((value >>> i) & 1) != 0 ? mask : 0));
    }
  }
}
