package org.dynamisengine.texture.image;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SegmentAllocator;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import org.dynamisengine.texture.internal.color.Transfer;

/** Operations on uncompressed image storage. */
public final class Images {
  private static final ValueLayout.OfShort U16 =
      ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final ValueLayout.OfFloat F32 =
      ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  private Images() {}

  /** Expands stored channels to tightly packed linear RGBA floats.
   *
   * @param image source view
   * @return automatically managed linear image with straight alpha
   */
  public static Image toWorking(Image image) {
    return toWorking(image, Arena.ofAuto());
  }

  /** Expands colour to linear RGBA floats using caller-owned storage.
   *
   * @param image source view
   * @param allocator destination allocator
   * @return linear image with straight alpha
   */
  public static Image toWorking(Image image, SegmentAllocator allocator) {
    PixelFormat format = image.format();
    if (format.isSigned()) {
      throw new IllegalArgumentException("cannot expand " + format + " to working colour");
    }
    long stride = (long) image.width() * 16;
    MemorySegment result = allocator.allocate(Math.multiplyExact(stride, image.height()), 4);
    for (int y = 0; y < image.height(); y++) {
      for (int x = 0; x < image.width(); x++) {
        long src = y * image.rowStride() + (long) x * format.bytesPerPixel();
        long dst = y * stride + x * 16L;
        for (int c = 0; c < 4; c++) {
          float value = 1;
          if (c == 2 && format.channels() == 2) {
            value = 0;
          } else if (c < 3 || format.hasAlpha()) {
            int channel = format.channels() == 1 ? 0 : c;
            value = sample(image, src + (long) channel * format.bytesPerChannel(),
                c < 3 && image.colorSpace() == ColorSpace.SRGB);
          }
          result.set(F32, dst + c * 4, value);
        }
      }
    }
    return new Image(image.width(), image.height(), PixelFormat.RGBA32_SFLOAT,
        ColorSpace.LINEAR, stride, result);
  }

  /** Checks all stored floating-point channels for NaN and infinity.
   *
   * @param image source view, including any row padding
   * @throws IllegalArgumentException with coordinates and channel of the first non-finite sample
   */
  public static void requireFinite(Image image) {
    if (!image.format().isFloat()) {
      return;
    }
    int bytes = image.format().bytesPerChannel();
    for (int y = 0; y < image.height(); y++) {
      for (int x = 0; x < image.width(); x++) {
        for (int c = 0; c < 4; c++) {
          long offset = y * image.rowStride() + (4L * x + c) * bytes;
          float value = bytes == 4 ? image.pixels().get(F32, offset)
              : Float.float16ToFloat(image.pixels().get(U16, offset));
          if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("non-finite sample at x=" + x + ", y=" + y
                + ", channel=" + "RGBA".charAt(c));
          }
        }
      }
    }
  }

  private static float sample(Image image, long offset, boolean srgb) {
    MemorySegment pixels = image.pixels();
    if (image.format().bytesPerChannel() == 1) {
      int code = Byte.toUnsignedInt(pixels.get(ValueLayout.JAVA_BYTE, offset));
      return (float) (srgb ? Transfer.fromSrgb8(code) : code / 255.0);
    }
    double value = switch (image.format()) {
      case RGBA16_SFLOAT -> Float.float16ToFloat(pixels.get(U16, offset));
      case RGBA32_SFLOAT -> pixels.get(F32, offset);
      case RGBA32_Q24 -> pixels.get(
          ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN), offset) * 0x1.0p-24;
      default -> Short.toUnsignedInt(pixels.get(U16, offset)) / 65535.0;
    };
    return (float) (srgb ? Transfer.srgbToLinear(value) : value);
  }
}
