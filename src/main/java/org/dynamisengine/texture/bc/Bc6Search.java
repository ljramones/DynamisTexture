package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;

/** Per-worker BC6H endpoint fitting, precision selection and discrete refinement. */
final class Bc6Search implements BlockDriver.Worker {
  private static final int[] PARTITIONS = new int[32];
  private static final int[] ONE = {10, 11, 12, 13};
  private static final int[] TWO = {9, 1, 0, 5, 6, 7, 8, 2, 3, 4};
  private static final short[][][] QUANT = new short[2][17][];

  static {
    for (int shape = 0; shape < PARTITIONS.length; shape++) {
      int packed = Bc7Format.partition(2, shape);
      for (int i = 0; i < 16; i++) {
        PARTITIONS[shape] |= ((packed >>> (i * 2)) & 1) << i;
      }
    }
    for (int s = 0; s <= 1; s++) {
      for (var mode : Bc6Mode.MODES) {
        int width = mode.widths[0];
        if (QUANT[s][width] != null) {
          continue;
        }
        short[] table = new short[0x7c00];
        int max = (1 << (width - s)) - 1;
        int q = 0;
        for (int v = 0; v < table.length; v++) {
          // Duplicate decoded codes exist at 16 bits. Advance across each plateau.
          while (q < max && Math.abs(decoded(q + 1, width, s != 0) - v)
              <= Math.abs(decoded(q, width, s != 0) - v)) {
            q++;
          }
          table[v] = (short) q;
        }
        QUANT[s][width] = table;
      }
    }
  }

  private final BlockQuality quality;
  private final boolean signed;
  private final BlockBits bits = new BlockBits();
  private final Bc6Fit[] fits = {new Bc6Fit(), new Bc6Fit()};
  private final int[] raw = new int[12];
  private final int[] saved = new int[12];
  private final int[] expanded = new int[12];
  private final int[] palette = new int[48];
  private final int[] indices = new int[16];
  private final int[] chosen = new int[16];
  private int[][] pixels;
  private int active;
  private int shape;
  private int bestShape;
  private Bc6Mode bestMode;
  private long best;

  Bc6Search(BlockQuality quality, boolean signed) {
    this.quality = quality;
    this.signed = signed;
  }

  private static int decoded(int q, int width, boolean signed) {
    return Bc6Mode.finish(Bc6Mode.unquantize(q, width, signed), signed);
  }

  @Override
  public void encode(int[][] samples, int mask, MemorySegment out, long offset) {
    pixels = samples;
    active = mask;
    if (!signed) {
      for (int m = mask; m != 0; m &= m - 1) {
        int[] pixel = samples[Integer.numberOfTrailingZeros(m)];
        for (int c = 0; c < 3; c++) {
          pixel[c] = Math.max(0, pixel[c]);
        }
      }
    }
    best = Long.MAX_VALUE;
    shape = 0;
    int iterations = quality == BlockQuality.FAST ? 1 : 3;
    fits[0].fit(pixels, mask, 0, 4, iterations);
    for (int id : ONE) {
      tryMode(Bc6Mode.MODES[id]);
    }
    int shapes = switch (quality) {
      case FAST -> 0;
      case BALANCED -> 12;
      case BEST -> 32;
    };
    for (shape = 0; shape < shapes && best > 0; shape++) {
      int second = PARTITIONS[shape];
      int a = mask & ~second;
      int b = mask & second;
      fits[0].fit(pixels, a, 0, 3, iterations);
      fits[1].fit(pixels, b, Bc7Format.anchor(2, shape, 1), 3, iterations);
      int modes = quality == BlockQuality.BALANCED ? 6 : TWO.length;
      for (int i = 0; i < modes; i++) {
        tryMode(Bc6Mode.MODES[TWO[i]]);
      }
    }
    if (quality != BlockQuality.FAST && best > 0) {
      refine();
    }
    bits.clear();
    bestMode.writeFields(bits, saved);
    int anchor = 0;
    if (bestMode.subsets == 2) {
      bits.put(5, bestShape);
      anchor = Bc7Format.anchor(2, bestShape, 1);
    }
    for (int i = 0; i < 16; i++) {
      bits.put(bestMode.indexBits - (i == 0 || i == anchor ? 1 : 0), chosen[i]);
    }
    bits.writeTo(out, offset);
  }

  private void tryMode(Bc6Mode mode) {
    int width = mode.widths[0];
    short[] table = QUANT[signed ? 1 : 0][width];
    for (int j = 0; j < mode.subsets * 6; j++) {
      int v = Math.clamp(fits[j / 6].ends[j % 6], signed ? -31743 : 0, 31743);
      int q = Short.toUnsignedInt(table[Math.abs(v)]) * Integer.signum(v);
      if (mode.transformed && j >= 3) {
        int delta = Bc6Mode.extend(q - raw[j % 3], width);
        int span = 1 << (mode.widths[j] - 1);
        q = Math.clamp(delta, -span, span - 1);
      }
      raw[j] = q & ((1 << mode.widths[j]) - 1);
    }
    evaluate(mode, true);
  }

  private void expand(Bc6Mode mode) {
    int width = mode.widths[0];
    int mask = (1 << width) - 1;
    for (int j = 0; j < mode.subsets * 6; j++) {
      int v = raw[j];
      if (mode.transformed && j >= 3) {
        v = (raw[j % 3] + Bc6Mode.extend(v, mode.widths[j])) & mask;
      }
      expanded[j] = Bc6Mode.unquantize(signed ? Bc6Mode.extend(v, width) : v, width, signed);
    }
  }

  private void evaluate(Bc6Mode mode, boolean bound) {
    expand(mode);
    if (signed && mode.widths[0] == 16) {
      for (int j = 0; j < 6; j++) {
        if (expanded[j] == -32768) {
          return;
        }
      }
    }
    long error = 0;
    int subsetMask = mode.subsets == 1 ? 0 : PARTITIONS[shape];
    for (int s = 0; s < mode.subsets; s++) {
      int mask = active & (s == 0 ? ~subsetMask : subsetMask);
      if (mask == 0) {
        continue;
      }
      if (bound && outsideError(s) >= best - error) {
        return;
      }
      int anchor = s == 0 ? 0 : Bc7Format.anchor(2, shape, 1);
      error += score(mode.indexBits, s * 6, mask, anchor, best - error);
      if (error >= best) {
        return;
      }
    }
    best = error;
    bestMode = mode;
    bestShape = shape;
    System.arraycopy(raw, 0, saved, 0, mode.subsets * 6);
    System.arraycopy(indices, 0, chosen, 0, 16);
    for (int m = ~active & 65535; m != 0; m &= m - 1) {
      chosen[Integer.numberOfTrailingZeros(m)] = 0;
    }
  }

  // The most distant source sample outside each palette interval must incur this error.
  private long outsideError(int s) {
    long sum = 0;
    for (int c = 0; c < 3; c++) {
      int a = Bc6Mode.finish(expanded[s * 6 + c], signed);
      int b = Bc6Mode.finish(expanded[s * 6 + c + 3], signed);
      long lo = Math.max(0, Math.min(a, b) - fits[s].minimum[c]);
      long hi = Math.max(0, fits[s].maximum[c] - Math.max(a, b));
      sum += lo * lo + hi * hi;
    }
    return sum;
  }

  private long score(int indexBits, int base, int mask, int anchor, long limit) {
    int[] weights = Bc7Format.WEIGHTS[indexBits];
    for (int i = 0; i < weights.length; i++) {
      for (int c = 0; c < 3; c++) {
        palette[3 * i + c] = Bc6Mode.finish(Bc7Format.mix(expanded[base + c],
            expanded[base + 3 + c], weights[i]), signed);
      }
    }
    long total = 0;
    for (int m = mask; m != 0; m &= m - 1) {
      int pos = Integer.numberOfTrailingZeros(m);
      int[] p = pixels[pos];
      int count = pos == anchor ? weights.length / 2 : weights.length;
      long lowest = Long.MAX_VALUE;
      int nearest = 0;
      for (int i = 0; i < count; i++) {
        long r = p[0] - palette[3 * i];
        long g = p[1] - palette[3 * i + 1];
        long b = p[2] - palette[3 * i + 2];
        long cost = r * r + g * g + b * b;
        if (cost < lowest) {
          nearest = i;
          lowest = cost;
        }
      }
      indices[pos] = nearest;
      total += lowest;
      if (total >= limit) {
        break;
      }
    }
    return total;
  }

  private void refine() {
    shape = bestShape;
    long previous;
    do {
      previous = best;
      for (int j = 0; j < bestMode.subsets * 6; j++) {
        int width = bestMode.widths[j];
        for (int step = -1; step <= 1; step += 2) {
          System.arraycopy(saved, 0, raw, 0, saved.length);
          raw[j] = (raw[j] + step) & ((1 << width) - 1);
          evaluate(bestMode, false);
        }
      }
    } while (quality == BlockQuality.BEST && best < previous && best > 0);
  }
}
