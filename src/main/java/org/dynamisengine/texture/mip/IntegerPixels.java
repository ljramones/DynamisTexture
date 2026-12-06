package org.dynamisengine.texture.mip;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;

/** Integer-only operations shared by base conversion, both filter passes and quantization. */
final class IntegerPixels {
  static final int UNIT = 65535;
  static final ValueLayout.OfShort U16 =
      ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final ValueLayout.OfInt BITS =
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
        long dst = ((long) y * source.width() + x) * 8;
        for (int c = 0; c < 4; c++) {
          int value;
          if (c == 3 && !format.hasAlpha()) {
            value = UNIT;
          } else if (c == 2 && format.channels() == 2) {
            value = 0;
          } else {
            int channel = format.channels() == 1 ? 0 : c;
            long at = src + channel * format.bytesPerChannel();
            if (format.bytesPerChannel() == 1) {
              int b = source.pixels().get(ValueLayout.JAVA_BYTE, at) & 255;
              value = srgb && c < 3 ? MipPlan.FROM_8[b] : b * 257;
            } else {
              int v = format.isFloat() ? fromBits(source.pixels().get(BITS, at))
                  : source.pixels().get(U16, at) & UNIT;
              value = srgb && c < 3 ? MipPlan.FROM_16[v] : v;
            }
          }
          output.set(U16, dst + 2 * c, (short) value);
        }
        if (normal) {
          normalize(output, dst);
        }
      }
    }
  }

  private static int fromBits(int bits) {
    if (bits <= 0 || bits > 0x7f800000) {
      return 0;
    }
    if (bits >= 0x3f800000) {
      return UNIT;
    }
    int shift = 150 - (bits >>> 23);
    if (shift > 40) {
      return 0;
    }
    long product = ((bits & 0x7fffff) | 0x800000) * (long) UNIT;
    return (int) ((product + (1L << (shift - 1))) >> shift);
  }

  static void normalize(MemorySegment pixels, long at) {
    int x = signed(pixels, at);
    int y = signed(pixels, at + 2);
    int z = signed(pixels, at + 4);
    long square = (long) x * x + (long) y * y + (long) z * z;
    if (square <= MipPlan.NORMAL_FALLBACK_SQUARED) {
      pixels.set(U16, at, (short) 32768);
      pixels.set(U16, at + 2, (short) 32768);
      pixels.set(U16, at + 4, (short) UNIT);
    } else {
      long length = sqrt(square << 28);
      pixels.set(U16, at, component(x, length));
      pixels.set(U16, at + 2, component(y, length));
      pixels.set(U16, at + 4, component(z, length));
    }
  }

  private static int signed(MemorySegment pixels, long at) {
    return 2 * (pixels.get(U16, at) & UNIT) - UNIT;
  }

  private static long sqrt(long n) {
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
    return root;
  }

  private static short component(int v, long length) {
    long numerator = (length + v * 16384) * UNIT;
    return (short) Math.clamp((numerator + length) / (length * 2), 0, UNIT);
  }

  static int unorm8(int value) {
    return (255 * value + 32767) / UNIT;
  }

  static int snorm8(int value) {
    int signed = 2 * value - UNIT;
    return Integer.signum(signed) * ((127 * Math.abs(signed) + 32767) / UNIT);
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
