package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;

/** BC6H endpoint reconstruction and binary16 palette interpolation (D3D 11.3 §19.5.13). */
final class Bc6Unpack {
  private final BlockBits bits = new BlockBits();
  private final int[] endpoints = new int[12];
  private final boolean signed;

  Bc6Unpack(boolean signed) {
    this.signed = signed;
  }

  void unpack(MemorySegment input, long offset, byte[] tile) {
    bits.readFrom(input, offset);
    int tag = bits.read(2);
    if (tag >= 2) {
      tag |= bits.read(3) << 2;
    }
    var mode = Bc6Mode.BY_TAG[tag];
    if (mode == null) {
      java.util.Arrays.fill(tile, (byte) 0);
      for (int i = 7; i < tile.length; i += 8) {
        tile[i] = 0x3c;
      }
      return;
    }

    mode.readFields(bits, endpoints);
    int width = mode.widths[0];
    int mask = (1 << width) - 1;
    for (int j = mode.subsets * 6 - 1; j >= 0; j--) {
      int raw = endpoints[j];
      if (mode.transformed && j >= 3) {
        raw = (endpoints[j % 3] + Bc6Mode.extend(raw, mode.widths[j])) & mask;
      }
      endpoints[j] = Bc6Mode.unquantize(signed ? Bc6Mode.extend(raw, width) : raw, width, signed);
    }
    int shape = mode.subsets == 1 ? 0 : bits.read(5);
    int partition = Bc7Format.partition(mode.subsets, shape);
    int anchor = mode.subsets == 1 ? 0 : Bc7Format.anchor(2, shape, 1);
    for (int i = 0; i < 16; i++) {
      int base = ((partition >>> (2 * i)) & 1) * 6;
      int index = bits.read(mode.indexBits - (i == 0 || i == anchor ? 1 : 0));
      int w = Bc7Format.WEIGHTS[mode.indexBits][index];
      for (int c = 0; c < 3; c++) {
        int v = Bc6Mode.finish(Bc7Format.mix(endpoints[base + c], endpoints[base + 3 + c], w),
            signed);
        int half = v < 0 ? -v | 0x8000 : v;
        tile[i * 8 + c * 2] = (byte) half;
        tile[i * 8 + c * 2 + 1] = (byte) (half >>> 8);
      }
      tile[i * 8 + 6] = 0;
      tile[i * 8 + 7] = 0x3c;
    }
  }
}
