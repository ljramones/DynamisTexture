package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;

/** Replays only the pinned reference's interpolation rule, for diagnosing bit disagreements. */
public final class Bc6ReferencePalette {
  private final BlockBits cursor = new BlockBits();
  private final int[] endpoints = new int[12];
  private final int[] result = new int[64];

  public int[] predict(MemorySegment blocks, long offset, boolean signed) {
    cursor.readFrom(blocks, offset);
    int tag = cursor.read(2);
    if (tag >= 2) tag |= cursor.read(3) << 2;
    var mode = Bc6Mode.BY_TAG[tag];
    java.util.Arrays.fill(result, 0);
    for (int i = 0; i < 16; i++) result[i * 4 + 3] = 0x3c00;
    if (mode == null) return result;
    mode.readFields(cursor, endpoints);
    // AMD's tag-10 by[4] expression follows a semicolon and is discarded.
    if (tag == 10) endpoints[8] &= 15;
    int precision = mode.widths[0];
    for (int j = 6 * mode.subsets - 1; j >= 0; j--) {
      int q = endpoints[j];
      if (mode.transformed && j >= 3) {
        q = (endpoints[j % 3] + Bc6Mode.extend(q, mode.widths[j])) & ((1 << precision) - 1);
      }
      endpoints[j] = Bc6Mode.unquantize(signed ? Bc6Mode.extend(q, precision) : q, precision, signed);
    }
    int shape = mode.subsets == 1 ? 0 : cursor.read(5);
    int anchor = mode.subsets == 1 ? 0 : Bc7Format.anchor(2, shape, 1);
    int mask = Bc7Format.partition(mode.subsets, shape);
    for (int i = 0; i < 16; i++) {
      int w = Bc7Format.WEIGHTS[mode.indexBits][cursor.read(mode.indexBits - (i == 0 || i == anchor ? 1 : 0))];
      int subset = ((mask >>> (2 * i)) & 1) * 6;
      for (int c = 0; c < 3; c++) {
        int numerator = (64 - w) * endpoints[subset + c] + w * endpoints[subset + 3 + c];
        int v = Bc6Mode.finish(numerator / 64, signed);
        result[4*i+c] = v < 0 ? 0x8000 | -v : v;
      }
    }
    return result;
  }
}
