package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Exact-fraction BC4 search, shared by both planes of BC5. */
final class ScalarSearch implements BlockDriver.Worker {
  private static final ValueLayout.OfLong LE = ValueLayout.JAVA_LONG_UNALIGNED
      .withOrder(ByteOrder.LITTLE_ENDIAN);
  private final BlockQuality quality;
  private final int bias;
  private final int maximum;
  private final int channels;
  private final int[] codes = new int[16];
  private final int[] weights = new int[16];
  private final int[] palette = new int[8];
  private int count;
  private int best;
  private int first;
  private int second;

  ScalarSearch(BlockQuality quality, boolean signed, int channels) {
    this.quality = quality;
    this.channels = channels;
    bias = signed ? 127 : 0;
    maximum = signed ? 254 : 255;
  }

  @Override
  public void encode(int[][] pixels, int mask, MemorySegment output, long offset) {
    for (int c = 0; c < channels; c++) {
      output.set(LE, offset + 8L * c, plane(pixels, mask, c));
    }
  }

  long plane(int[][] pixels, int mask, int channel) {
    count = 0;
    for (int bits = mask; bits != 0; bits &= bits - 1) {
      codes[count++] = Math.max(0, pixels[Integer.numberOfTrailingZeros(bits)][channel] + bias);
    }
    Arrays.sort(codes, 0, count);
    int unique = 0;
    for (int i = 0; i < count; i++) {
      if (unique == 0 || codes[i] != codes[unique - 1]) {
        codes[unique] = codes[i];
        weights[unique++] = 0;
      }
      weights[unique - 1]++;
    }
    count = unique;
    int lo = codes[0];
    int hi = codes[count - 1];
    best = Integer.MAX_VALUE;
    consider(hi, lo);
    if (best != 0) {
      int innerLo = lo == 0 ? codes[1] : lo;
      int innerHi = hi == maximum ? codes[count - 2] : hi;
      consider(innerLo, innerHi);
      consider(lo, hi);
      if (quality != BlockQuality.FAST && best != 0) {
        neighbourhood(hi, lo);
        neighbourhood(innerLo, innerHi);
      }
      if (quality == BlockQuality.BEST && best != 0) {
        var tree = bias == 0 ? Unsigned.TREE : Signed.TREE;
        visit(tree, 0, 0, 0, 256);
      }
    }
    fillPalette(first, second, maximum, palette);
    long block = ((first - bias) & 255) | (((second - bias) & 255L) << 8);
    for (int bits = mask; bits != 0; bits &= bits - 1) {
      int i = Integer.numberOfTrailingZeros(bits);
      int value = 35 * Math.max(0, pixels[i][channel] + bias);
      int index = 0;
      for (int k = 1; k < 8; k++) {
        if (Math.abs(value - palette[k]) < Math.abs(value - palette[index])) {
          index = k;
        }
      }
      block |= (long) index << (16 + 3 * i);
    }
    return block;
  }

  private void neighbourhood(int a, int b) {
    for (int x = Math.max(0, a - 2); x <= Math.min(maximum, a + 2); x++) {
      for (int y = Math.max(0, b - 2); y <= Math.min(maximum, b + 2); y++) {
        consider(x, y);
      }
    }
  }

  private void visit(Bounds tree, int node, int a, int b, int size) {
    short[] minima = tree.nodes[node];
    int lower = 0;
    for (int i = 0; i < count; i++) {
      int d = minima[codes[i]];
      lower += weights[i] * d * d;
      if (lower >= best) {
        return;
      }
    }
    if (size == 4) {
      for (int x = a; x < Math.min(a + 4, maximum + 1); x++) {
        for (int y = b; y < Math.min(b + 4, maximum + 1); y++) {
          consider(x, y);
        }
      }
    } else {
      int half = size / 2;
      for (int quadrant = 0; quadrant < 4; quadrant++) {
        visit(tree, 4 * node + 1 + quadrant, a + (quadrant >> 1) * half,
            b + (quadrant & 1) * half, half);
      }
    }
  }

  private void consider(int a, int b) {
    int lo = Math.min(a, b);
    short[] row = Distances.ROWS[a > b ? 1 : 0][Math.abs(a - b)];
    int sum = 0;
    for (int i = 0; i < count; i++) {
      int v = codes[i];
      int d = row[255 + v - lo];
      if (a <= b) {
        d = Math.min(d, 35 * Math.min(v, maximum - v));
      }
      sum += weights[i] * d * d;
      if (sum >= best) {
        return;
      }
    }
    best = sum;
    first = a;
    second = b;
  }

  private static void fillPalette(int a, int b, int maximum, int[] p) {
    p[0] = 35 * a;
    p[1] = 35 * b;
    p[6] = 0;
    p[7] = 35 * maximum;
    int denominator = a > b ? 7 : 5;
    for (int k = 2; k <= denominator; k++) {
      p[k] = (35 / denominator) * ((denominator + 1 - k) * a + (k - 1) * b);
    }
  }

  private static final class Distances {
    static final short[][][] ROWS = build();

    private static short[][][] build() {
      short[][][] rows = new short[2][256][511];
      for (int mode = 0; mode < 2; mode++) {
        int denominator = mode == 0 ? 5 : 7;
        for (int span = 0; span < 256; span++) {
          for (int v = -255; v <= 255; v++) {
            int index = span == 0 ? 0 : Math.clamp((2 * v * denominator + span)
                / (2 * span), 0, denominator);
            int delta = 35 * v - (35 / denominator) * index * span;
            rows[mode][span][v + 255] = (short) Math.abs(delta);
          }
        }
      }
      return rows;
    }
  }

  // Each entry is the smallest absolute error for a single source code anywhere in the
  // endpoint rectangle. Summing weighted squared minima can only underestimate its best SSE.
  private static final class Bounds {
    final short[][] nodes = new short[5461][];
    final int maximum;

    Bounds(int maximum) {
      this.maximum = maximum;
      build(0, 0, 0, 256);
    }

    private void build(int node, int a, int b, int size) {
      short[] values = new short[maximum + 1];
      Arrays.fill(values, Short.MAX_VALUE);
      nodes[node] = values;
      if (size == 4) {
        for (int x = a; x < Math.min(maximum + 1, a + size); x++) {
          for (int y = b; y < Math.min(maximum + 1, b + size); y++) {
            int lo = Math.min(x, y);
            short[] row = Distances.ROWS[x > y ? 1 : 0][Math.abs(x - y)];
            for (int v = 0; v <= maximum; v++) {
              int d = row[255 + v - lo];
              if (x <= y) {
                d = Math.min(d, 35 * Math.min(v, maximum - v));
              }
              values[v] = (short) Math.min(values[v], d);
            }
          }
        }
      } else {
        for (int q = 0; q < 4; q++) {
          int child = 4 * node + 1 + q;
          build(child, a + (q >> 1) * size / 2, b + (q & 1) * size / 2, size / 2);
          for (int v = 0; v <= maximum; v++) {
            values[v] = (short) Math.min(values[v], nodes[child][v]);
          }
        }
      }
    }
  }

  private static final class Unsigned {
    static final Bounds TREE = new Bounds(255);
  }

  private static final class Signed {
    static final Bounds TREE = new Bounds(254);
  }
}
