package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;
import java.util.Arrays;

/** Deterministic partition ranking and per-block rate-fixed mode selection. */
final class BlockSearch implements BlockDriver.Worker {
  private static final int[][][] MASKS = partitionMasks();
  private static final int[][] SOLID = solidCodes();
  private int[][] rgba;
  private final PlaneFit plane;
  private final BlockBits bits = new BlockBits();
  private final int[][] endpoints = new int[6][4];
  private final int[][] index = new int[2][16];
  private final double[][] ranks = new double[4][64];
  private final int[] shortlist;
  private final int[][] sums = new int[64][4];
  private final int iterations;
  private int valid;
  private boolean binary;
  private boolean opaque;
  private int best;

  private final boolean unusedAlpha;

  BlockSearch(BlockSettings settings) {
    int partitions = switch (settings.quality()) {
      case FAST -> 1;
      case BALANCED -> 3;
      case BEST -> 64;
    };
    shortlist = new int[partitions];
    iterations = switch (settings.quality()) {
      case FAST -> 1;
      case BALANCED -> 2;
      case BEST -> 4;
    };
    unusedAlpha = settings.alphaPolicy() == AlphaPolicy.NONE;
    plane = new PlaneFit(unusedAlpha);
  }

  private static int[][][] partitionMasks() {
    int[][][] masks = new int[4][64][3];
    for (int n = 1; n <= 3; n++) {
      for (int p = 0; p < 64; p++) {
        int pattern = Bc7Format.partition(n, p);
        for (int i = 0; i < 16; i++) {
          masks[n][p][(pattern >>> (2 * i)) & 3] |= 1 << i;
        }
      }
    }
    return masks;
  }

  private static int[][] solidCodes() {
    // Mode 5's seven-bit colour endpoints can reproduce every byte at weight 21/64.
    int[][] codes = new int[256][2];
    for (int a = 0; a < 128; a++) {
      for (int b = 0; b < 128; b++) {
        int v = Bc7Format.mix(Bc7Format.expand(a, 7), Bc7Format.expand(b, 7), 21);
        codes[v][0] = a;
        codes[v][1] = b;
      }
    }
    return codes;
  }

  @Override
  public void encode(int[][] pixels, int mask, MemorySegment output, long offset) {
    if (encodeModes(pixels, mask, output, offset, 0, 7) == Integer.MAX_VALUE) {
      throw new IllegalStateException("no feasible BC7 fit");
    }
  }

  // The comparison oracle restricts this same production search to the reference block's mode.
  int encodeModes(int[][] pixels, int mask, MemorySegment output, long offset,
      int firstMode, int lastMode) {
    rgba = pixels;
    valid = mask;
    opaque = true;
    binary = true;
    boolean solid = true;
    for (int m = mask; m != 0; m &= m - 1) {
      int[] pixel = rgba[Integer.numberOfTrailingZeros(m)];
      opaque = opaque && pixel[3] == 255;
      binary = binary && (pixel[3] == 0 || pixel[3] == 255);
      solid = solid && Arrays.equals(pixel, rgba[0]);
    }
    if (unusedAlpha && !opaque) {
      throw new IllegalArgumentException("NONE requires alpha 255 in every source texel");
    }
    if (solid && firstMode <= 5 && lastMode >= 5) {
      best = 0;
      writeSolid();
    } else {
      best = Integer.MAX_VALUE;
      rankPartitions();
      for (int mode = Math.max(firstMode, opaque ? 0 : 4); mode <= lastMode && best > 0; mode++) {
        int subsets = Bc7Format.SUBSETS[mode];
        int trials = select(mode);
        for (int t = 0; t < trials; t++) {
          int id = shortlist[t];
          int rotations = Bc7Format.SECOND_BITS[mode] == 0 ? 1 : 4;
          for (int rotation = 0; rotation < rotations; rotation++) {
            for (int sel = 0; sel < (mode == 4 ? 2 : 1); sel++) {
              int error = fit(mode, subsets, id, rotation, sel);
              if (error < best) {
                best = error;
                pack(mode, id, rotation, sel);
              }
            }
          }
        }
      }
    }
    if (best != Integer.MAX_VALUE) {
      bits.writeTo(output, offset);
    }
    return best;
  }

  private void writeSolid() {
    for (int c = 0; c < 3; c++) {
      endpoints[0][c] = SOLID[rgba[0][c]][0];
      endpoints[1][c] = SOLID[rgba[0][c]][1];
    }
    endpoints[0][3] = rgba[0][3];
    endpoints[1][3] = rgba[0][3];
    Arrays.fill(index[0], 1);
    Arrays.fill(index[1], 0);
    pack(5, 0, 0, 0);
  }

  private void rankPartitions() {
    // Cache all sixteen subset sums for each group of four texels.
    for (int row = 0; row < 4; row++) {
      int base = row * 16;
      for (int nibble = 1; nibble < 16; nibble++) {
        int last = Integer.numberOfTrailingZeros(nibble);
        int[] prev = sums[base + (nibble & (nibble - 1))];
        for (int c = 0; c < 4; c++) {
          sums[base + nibble][c] = prev[c] + rgba[4 * row + last][c];
        }
      }
    }
    for (int n = 2; n <= (opaque ? 3 : 2); n++) {
      for (int p = 0; p < 64; p++) {
        double score = 0;
        for (int subset = 0; subset < n; subset++) {
          int mask = MASKS[n][p][subset] & valid;
          int count = Integer.bitCount(mask);
          if (count > 0) {
            int[] a = sums[mask & 15];
            int[] b = sums[16 + ((mask >>> 4) & 15)];
            int[] c = sums[32 + ((mask >>> 8) & 15)];
            int[] d = sums[48 + (mask >>> 12)];
            int squares = 0;
            for (int k = 0; k < (opaque ? 3 : 4); k++) {
              int sum = a[k] + b[k] + c[k] + d[k];
              squares += sum * sum;
            }
            score += (double) squares / count;
          }
        }
        ranks[n][p] = score;
      }
    }
  }

  private int select(int mode) {
    int n = Bc7Format.SUBSETS[mode];
    int limit = 1 << Bc7Format.PARTITION_BITS[mode];
    int size = 0;
    for (int id = 0; id < limit; id++) {
      int at = size;
      while (at > 0 && ranks[n][id] > ranks[n][shortlist[at - 1]]) {
        at--;
      }
      if (at < shortlist.length) {
        size = Math.min(shortlist.length, size + 1);
        System.arraycopy(shortlist, at, shortlist, at + 1, size - at - 1);
        shortlist[at] = id;
      }
    }
    return size;
  }

  private int fit(int mode, int n, int id, int rotation, int selection) {
    int first = Bc7Format.INDEX_BITS[mode];
    int second = Bc7Format.SECOND_BITS[mode];
    int error = 0;
    for (int s = 0; s < n; s++) {
      int mask = MASKS[n][id][s] & valid;
      int dimensions = second != 0 || Bc7Format.ALPHA_BITS[mode] == 0 ? 3 : 4;
      int part = fitPlane(mode, s, mask, rotation, selection, 0, dimensions,
          selection == 0 ? first : second);
      if (part >= best - error) {
        return Integer.MAX_VALUE;
      }
      error += part;
      if (second != 0) {
        part = fitPlane(mode, s, mask, rotation, 1 - selection, 3, 1,
            selection == 0 ? second : first);
        if (part >= best - error) {
          return Integer.MAX_VALUE;
        }
        error += part;
      }
    }
    return error;
  }

  private int fitPlane(int mode, int subset, int mask, int rotation, int stream, int first,
      int dimensions, int precision) {
    plane.load(rgba, mask, rotation, first, dimensions, mode, binary);
    int error = plane.fit(mode, precision, iterations);
    if (error == Integer.MAX_VALUE) {
      return error;
    }
    System.arraycopy(plane.low, 0, endpoints[2 * subset], first, dimensions);
    System.arraycopy(plane.high, 0, endpoints[2 * subset + 1], first, dimensions);
    for (int m = mask; m != 0; m &= m - 1) {
      int i = Integer.numberOfTrailingZeros(m);
      index[stream][i] = plane.indices[i];
    }
    return error;
  }

  private void pack(int mode, int id, int rotation, int selector) {
    int n = Bc7Format.SUBSETS[mode];
    int second = Bc7Format.SECOND_BITS[mode];
    int first = Bc7Format.INDEX_BITS[mode];
    for (int s = 0; s < n; s++) {
      int mask = MASKS[n][id][s];
      int anchor = Bc7Format.anchor(n, id, s);
      orient(s, mask, anchor, 0, first, selector == 0 ? 0 : 3,
          second == 0 ? 4 : (selector == 0 ? 3 : 4));
      if (second != 0) {
        orient(s, mask, anchor, 1, second, selector == 0 ? 3 : 0, selector == 0 ? 4 : 3);
      }
    }
    bits.clear();
    bits.put(mode + 1, 1 << mode);
    bits.put(Bc7Format.PARTITION_BITS[mode], id);
    if (second > 0) {
      bits.put(2, rotation);
      if (mode == 4) {
        bits.put(1, selector);
      }
    }
    boolean pbits = Bc7Format.pbits(mode);
    for (int c = 0; c < 4; c++) {
      int depth = c == 3 ? Bc7Format.ALPHA_BITS[mode] : Bc7Format.RGB_BITS[mode];
      if (depth > 0) {
        for (int e = 0; e < 2 * n; e++) {
          bits.put(depth, endpoints[e][c] >>> (pbits ? 1 : 0));
        }
      }
    }
    if (pbits) {
      for (int e = 0; e < 2 * n; e += mode == 1 ? 2 : 1) {
        bits.put(1, endpoints[e][0] & 1);
      }
    }
    for (int planeIndex = 0; planeIndex < (second == 0 ? 1 : 2); planeIndex++) {
      int pattern = Bc7Format.partition(n, id);
      for (int i = 0; i < 16; i++) {
        int s = (pattern >>> (2 * i)) & 3;
        int count = planeIndex == 0 ? first : second;
        bits.put(count - (i == Bc7Format.anchor(n, id, s) ? 1 : 0), index[planeIndex][i]);
      }
    }
  }

  private void orient(int subset, int mask, int anchor, int stream, int depth, int from, int to) {
    int[] indices = index[stream];
    for (int unused = mask & ~valid; unused != 0; unused &= unused - 1) {
      indices[Integer.numberOfTrailingZeros(unused)] = 0;
    }
    if (indices[anchor] < (1 << (depth - 1))) {
      return;
    }
    for (int c = from; c < to; c++) {
      int value = endpoints[2 * subset][c];
      endpoints[2 * subset][c] = endpoints[2 * subset + 1][c];
      endpoints[2 * subset + 1][c] = value;
    }
    for (int m = mask; m != 0; m &= m - 1) {
      indices[Integer.numberOfTrailingZeros(m)] ^= (1 << depth) - 1;
    }
  }
}
