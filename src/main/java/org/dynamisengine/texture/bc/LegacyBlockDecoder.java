package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;

/** BC1–BC5 palettes, selectors and alpha planes. Reuse the palettes for an entire level. */
final class LegacyBlockDecoder {
  private static final ValueLayout.OfLong LE64 =
      ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private final int[] colour = new int[4];
  private final int[] scalar = new int[8];

  void unpack(BlockFormat format, boolean punchThrough, boolean signed, MemorySegment input,
      long offset, byte[] pixels) {
    long first = input.get(LE64, offset);
    switch (format) {
      case BC1 -> colours(first, false, punchThrough, pixels);
      case BC2 -> {
        colours(input.get(LE64, offset + 8), true, false, pixels);
        for (int i = 0; i < 16; i++) {
          pixels[4 * i + 3] = (byte) (17 * ((first >>> (4 * i)) & 15));
        }
      }
      case BC3 -> {
        colours(input.get(LE64, offset + 8), true, false, pixels);
        component(first, false, pixels, 3, 4);
      }
      case BC4 -> component(first, signed, pixels, 0, 1);
      case BC5 -> {
        component(first, signed, pixels, 0, 2);
        component(input.get(LE64, offset + 8), signed, pixels, 1, 2);
      }
      default -> throw new IllegalArgumentException("unexpected format " + format);
    }
  }

  private void colours(long block, boolean forceFour, boolean punchThrough, byte[] pixels) {
    int c0 = (int) block & 0xffff;
    int c1 = ((int) block >>> 16);
    boolean four = forceFour || c0 > c1;
    colour[0] = expand565(c0);
    colour[1] = expand565(c1);
    colour[2] = interpolate(colour[0], colour[1], four ? 2 : 1);
    colour[3] = four ? interpolate(colour[1], colour[0], 2) : 0;
    long selectors = block >>> 32;
    for (int i = 0; i < 16; i++, selectors >>>= 2) {
      int index = (int) selectors & 3;
      int rgb = colour[index];
      pixels[4 * i] = (byte) (rgb >>> 16);
      pixels[4 * i + 1] = (byte) (rgb >>> 8);
      pixels[4 * i + 2] = (byte) rgb;
      pixels[4 * i + 3] = (byte) (punchThrough && !four && index == 3 ? 0 : 255);
    }
  }

  private static int expand565(int v) {
    int r = v >>> 11;
    int g = (v >>> 5) & 63;
    int b = v & 31;
    return ((r << 3 | r >>> 2) << 16) | ((g << 2 | g >>> 4) << 8) | (b << 3 | b >>> 2);
  }

  private static int interpolate(int a, int b, int wa) {
    int rgb = 0;
    int bias = wa == 2 ? 1 : 0;
    for (int shift = 0; shift <= 16; shift += 8) {
      int v = (wa * ((a >>> shift) & 255) + ((b >>> shift) & 255) + bias) / (wa + 1);
      rgb |= v << shift;
    }
    return rgb;
  }

  private void component(long block, boolean signed, byte[] pixels, int channel, int stride) {
    int raw0 = signed ? (byte) block : (int) block & 255;
    int raw1 = signed ? (byte) (block >>> 8) : (int) (block >>> 8) & 255;
    int a = Math.max(-127, raw0);
    int b = Math.max(-127, raw1);
    scalar[0] = a;
    scalar[1] = b;
    int denominator = raw0 > raw1 ? 7 : 5;
    scalar[6] = signed ? -127 : 0;
    scalar[7] = signed ? 127 : 255;
    for (int k = 2; k <= denominator; k++) {
      int numerator = (denominator + 1 - k) * a + (k - 1) * b;
      scalar[k] = (numerator + Integer.signum(numerator) * (denominator / 2)) / denominator;
    }
    long selectors = block >>> 16;
    for (int i = 0; i < 16; i++, selectors >>>= 3) {
      pixels[channel + i * stride] = (byte) scalar[(int) selectors & 7];
    }
  }
}
