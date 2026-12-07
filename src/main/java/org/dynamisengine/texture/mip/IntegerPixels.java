package org.dynamisengine.texture.mip;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;

/** Integer-only operations shared by base conversion, both filter passes and quantization. */
final class IntegerPixels {
  static final int UNIT = 1 << 24;
  private static final ValueLayout.OfShort U16 =
      ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  static final ValueLayout.OfInt Q24 =
      ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  private IntegerPixels() {}

  static void expand(Image source, MemorySegment output, boolean normal) {
    var format = source.format();
    if (format.isSigned()) {
      throw new IllegalArgumentException("cannot expand " + format + " to working colour");
    }
    boolean srgb = source.colorSpace() == ColorSpace.SRGB && !normal;
    for (int y = 0; y < source.height(); y++) {
      for (int x = 0; x < source.width(); x++) {
        long src = y * source.rowStride() + (long) x * format.bytesPerPixel();
        long dst = ((long) y * source.width() + x) * 16;
        for (int c = 0; c < 4; c++) {
          int value;
          if (c == 3 && !format.hasAlpha()) {
            value = UNIT;
          } else if (c == 2 && format.channels() == 2) {
            value = 0;
          } else {
            int channel = format.channels() == 1 ? 0 : c;
            long at = src + channel * format.bytesPerChannel();
            boolean transfer = srgb && c < 3;
            if (format.bytesPerChannel() == 1) {
              int b = source.pixels().get(ValueLayout.JAVA_BYTE, at) & 255;
              value = transfer ? MipPlan.FROM_8[b] : linear(b, 255);
            } else if (format == PixelFormat.RGBA16_SFLOAT) {
              int bits = source.pixels().get(U16, at) & 65535;
              int exponent = bits >>> 10;
              int fraction = bits & 1023;
              int q = bits >= 32768 ? 0 : exponent == 0 ? fraction
                  : exponent >= 15 ? UNIT : (1024 + fraction) << (exponent - 1);
              value = transfer ? decodeWideSrgb(q) : q;
            } else if (format.bytesPerChannel() == 2) {
              int v = source.pixels().get(U16, at) & 65535;
              value = transfer ? MipPlan.FROM_16[v] : linear(v, 65535);
            } else {
              int word = source.pixels().get(Q24, at);
              int v = format.isFloat() ? fromBits(word) : Math.clamp(word, 0, UNIT);
              value = transfer ? decodeWideSrgb(v) : v;
            }
          }
          assert value >= 0 && value <= UNIT;
          output.set(Q24, dst + 4 * c, value);
        }
        if (normal) {
          normalize(output, dst);
        }
      }
    }
  }

  private static int linear(int code, int max) {
    long scaled = (long) code * UNIT + max / 2;
    assert scaled >= 0 && scaled < (1L << 40);
    return (int) (scaled / max);
  }

  private static int decodeWideSrgb(int code) {
    long position = (long) code * 65535;
    int lo = (int) (position >> 24);
    int fraction = (int) (position & (UNIT - 1));
    if (fraction == 0) {
      return MipPlan.FROM_16[lo];
    }
    int span = MipPlan.FROM_16[lo + 1] - MipPlan.FROM_16[lo];
    assert span >= 0 && (long) span * fraction <= (long) UNIT * UNIT;
    return MipPlan.FROM_16[lo] + (int) (((long) span * fraction + UNIT / 2) >> 24);
  }

  private static int fromBits(int bits) {
    if (bits <= 0 || bits > 0x7f800000) {
      return 0;
    }
    if (bits >= 0x3f800000) {
      return UNIT;
    }
    int shift = 126 - (bits >>> 23);
    if (shift > 24) {
      return 0;
    }
    int significand = (bits & 0x7fffff) | 0x800000;
    return shift == 0 ? significand : (int) ((significand + (1L << (shift - 1))) >> shift);
  }

  static void normalize(MemorySegment pixels, long at) {
    int x = signed(pixels, at);
    int y = signed(pixels, at + 4);
    int z = signed(pixels, at + 8);
    long square = (long) x * x + (long) y * y + (long) z * z;
    assert square >= 0 && square <= 3L * UNIT * UNIT;
    if (square == MipPlan.NORMAL_FALLBACK_SQUARED) {
      pixels.set(Q24, at, UNIT / 2);
      pixels.set(Q24, at + 4, UNIT / 2);
      pixels.set(Q24, at + 8, UNIT);
    } else {
      int shift = Math.min(24, (Long.numberOfLeadingZeros(square) - 1) / 2);
      long radicand = square << (2 * shift);
      assert radicand > 0 && (radicand >> (2 * shift)) == square;
      long length = sqrt(radicand);
      pixels.set(Q24, at, component(x, length, shift));
      pixels.set(Q24, at + 4, component(y, length, shift));
      pixels.set(Q24, at + 8, component(z, length, shift));
    }
  }

  private static int signed(MemorySegment pixels, long at) {
    int value = pixels.get(Q24, at);
    assert value >= 0 && value <= UNIT;
    return (value << 1) - UNIT;
  }

  private static long sqrt(long n) {
    final long original = n;
    assert n > 0;
    long root = 0;
    long bit = Long.highestOneBit(n);
    if ((Long.numberOfTrailingZeros(bit) & 1) != 0) {
      bit >>= 1;
    }
    while (bit != 0) {
      if (n >= root + bit) {
        n -= root + bit;
        root = (root >> 1) + bit;
      } else {
        root >>= 1;
      }
      bit >>= 2;
    }
    assert root > 0 && root <= original / root && root + 1 > original / (root + 1);
    return root;
  }

  private static int component(int v, long length, int shift) {
    long numerator = (length + ((long) v << shift)) * UNIT + length;
    assert numerator >= 0 && numerator < (1L << 58);
    return Math.clamp(numerator / (length * 2), 0, UNIT);
  }

  static int unorm8(int value) {
    assert value >= 0 && value <= UNIT;
    return (int) ((255L * value + UNIT / 2) >> 24);
  }

  static int snorm8(int value) {
    assert value >= 0 && value <= UNIT;
    int signed = (value << 1) - UNIT;
    int magnitude = (int) ((127L * Math.abs(signed) + UNIT / 2) >> 24);
    return signed < 0 ? -magnitude : magnitude;
  }

  static int srgb8(int value) {
    int low = 0;
    int high = MipPlan.TO_8.length;
    while (low < high) {
      int mid = (low + high) >>> 1;
      if (MipPlan.TO_8[mid] <= value) {
        low = mid + 1;
      } else {
        high = mid;
      }
    }
    return low;
  }
}
