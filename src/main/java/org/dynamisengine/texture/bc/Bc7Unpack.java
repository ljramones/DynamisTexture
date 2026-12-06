package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;
import java.util.Arrays;

/** Worker-local state for decoding one BC7 block. */
final class Bc7Unpack {
  private final BlockBits bits = new BlockBits();
  private final int[][] endpoint = new int[6][4];
  private final int[] first = new int[16];

  void unpack(MemorySegment input, long offset, byte[] pixels) {
    bits.readFrom(input, offset);
    int mode = 0;
    while (mode < 8 && bits.read(1) == 0) {
      mode++;
    }
    if (mode == 8) {
      Arrays.fill(pixels, (byte) 0);
      return;
    }
    int subsets = Bc7Format.SUBSETS[mode];
    int id = bits.read(Bc7Format.PARTITION_BITS[mode]);
    int partition = Bc7Format.partition(subsets, id);
    int secondBits = Bc7Format.SECOND_BITS[mode];
    int rotation = secondBits == 0 ? 0 : bits.read(2);
    int selection = mode == 4 ? bits.read(1) : 0;
    readEndpoints(mode, subsets * 2);
    int indexBits = Bc7Format.INDEX_BITS[mode];
    for (int i = 0; i < 16; i++) {
      int subset = (partition >>> (2 * i)) & 3;
      int anchor = Bc7Format.anchor(subsets, id, subset);
      first[i] = Bc7Format.WEIGHTS[indexBits][bits.read(indexBits - (i == anchor ? 1 : 0))];
    }
    for (int i = 0; i < 16; i++) {
      int end = 2 * ((partition >>> (2 * i)) & 3);
      int second = secondBits == 0 ? first[i]
          : Bc7Format.WEIGHTS[secondBits][bits.read(secondBits - (i == 0 ? 1 : 0))];
      for (int c = 0; c < 4; c++) {
        int w = (c == 3) == (selection == 0) ? second : first[i];
        int dest = c;
        if (rotation != 0) {
          if (c == 3) {
            dest = rotation - 1;
          } else if (c == rotation - 1) {
            dest = 3;
          }
        }
        pixels[4 * i + dest] = (byte) Bc7Format.mix(endpoint[end][c], endpoint[end + 1][c], w);
      }
    }
  }

  private void readEndpoints(int mode, int count) {
    for (int c = 0; c < 4; c++) {
      int precision = c == 3 ? Bc7Format.ALPHA_BITS[mode] : Bc7Format.RGB_BITS[mode];
      for (int e = 0; e < count; e++) {
        endpoint[e][c] = bits.read(precision);
      }
    }
    boolean extra = Bc7Format.pbits(mode);
    int p = 0;
    for (int e = 0; e < count; e++) {
      if (extra && (mode != 1 || (e & 1) == 0)) {
        p = bits.read(1);
      }
      for (int c = 0; c < 4; c++) {
        int precision = c == 3 ? Bc7Format.ALPHA_BITS[mode] : Bc7Format.RGB_BITS[mode];
        int value = endpoint[e][c];
        if (extra) {
          value = 2 * value + p;
        }
        endpoint[e][c] = precision == 0 ? 255
            : Bc7Format.expand(value, precision + (extra ? 1 : 0));
      }
    }
  }
}
