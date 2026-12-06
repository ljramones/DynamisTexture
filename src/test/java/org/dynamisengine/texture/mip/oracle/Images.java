package org.dynamisengine.texture.mip.oracle;

import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.PixelFormat;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SegmentAllocator;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;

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
    long stride = (long) image.width() * 16;
    MemorySegment result = allocator.allocate(Math.multiplyExact(stride, image.height()), 4);
    PixelFormat format = image.format();
    for (int y = 0; y < image.height(); y++) {
      for (int x = 0; x < image.width(); x++) {
        long src = y * image.rowStride() + (long) x * format.bytesPerPixel();
        long dst = y * stride + x * 16L;
        for (int c = 0; c < 4; c++) {
          float value = 1;
          if (c < 3 || format.hasAlpha()) {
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

  private static float sample(Image image, long offset, boolean srgb) {
    MemorySegment pixels = image.pixels();
    if (image.format().bytesPerChannel() == 1) {
      int code = Byte.toUnsignedInt(pixels.get(ValueLayout.JAVA_BYTE, offset));
      return (float) (srgb ? Transfer.fromSrgb8(code) : code / 255.0);
    }
    double value = image.format().isFloat() ? pixels.get(F32, offset)
        : Short.toUnsignedInt(pixels.get(U16, offset)) / 65535.0;
    return (float) (srgb ? Transfer.srgbToLinear(value) : value);
  }
}
