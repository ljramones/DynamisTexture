package org.dynamisengine.texture.mip;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.Images;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Packs linear radiance into the four uncompressed Vulkan HDR formats. */
public final class HdrQuantize {
  private static final ValueLayout.OfShort HALF =
      ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final ValueLayout.OfInt WORD =
      ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  private HdrQuantize() {}

  /** Packs all levels into tightly packed rows using the chain's allocator.
   *
   * @param chain linear RGBA32_SFLOAT levels
   * @param format uncompressed HDR output format
   * @return read-only little-endian payloads, largest mip first
   * @throws IllegalArgumentException for an unsupported format or non-finite input
   */
  public static List<MemorySegment> encode(MipChain chain, VkFormat format) {
    switch (format) {
      case R16G16B16A16_SFLOAT, R32G32B32A32_SFLOAT, B10G11R11_UFLOAT_PACK32,
          E5B9G9R9_UFLOAT_PACK32 -> { }
      default -> throw new IllegalArgumentException("unsupported HDR output " + format);
    }
    var levels = new ArrayList<MemorySegment>();
    for (Image image : chain.levels()) {
      if (image.format() != PixelFormat.RGBA32_SFLOAT || image.colorSpace() != ColorSpace.LINEAR) {
        throw new IllegalArgumentException("expected linear RGBA32_SFLOAT");
      }
      Images.requireFinite(image);
      long stride = (long) image.width() * format.blockBytes();
      var dst = chain.allocator().allocate(Math.multiplyExact(stride, image.height()), 4);
      for (int y = 0; y < image.height(); y++) {
        long srcRow = y * image.rowStride();
        if (format == VkFormat.R32G32B32A32_SFLOAT) {
          MemorySegment.copy(image.pixels(), srcRow, dst, y * stride, stride);
          continue;
        }
        for (int x = 0; x < image.width(); x++) {
          long at = srcRow + x * 16L;
          long out = y * stride + (long) x * format.blockBytes();
          if (format == VkFormat.R16G16B16A16_SFLOAT) {
            for (int c = 0; c < 4; c++) {
              float value = image.pixels().get(HdrMipGenerator.FLOAT, at + 4L * c);
              dst.set(HALF, out + 2L * c, Float.floatToFloat16(Math.clamp(value, -65504f, 65504f)));
            }
          } else {
            float r = image.pixels().get(HdrMipGenerator.FLOAT, at);
            float g = image.pixels().get(HdrMipGenerator.FLOAT, at + 4);
            float b = image.pixels().get(HdrMipGenerator.FLOAT, at + 8);
            int packed = format == VkFormat.E5B9G9R9_UFLOAT_PACK32 ? sharedExponent(r, g, b)
                : unsignedFloat(r, 6) | (unsignedFloat(g, 6) << 11) | (unsignedFloat(b, 5) << 22);
            dst.set(WORD, out, packed);
          }
        }
      }
      levels.add(dst.asReadOnly());
    }
    return List.copyOf(levels);
  }

  private static int unsignedFloat(float value, int fractionBits) {
    if (value <= 0f) {
      return 0;
    }
    float v = Math.min(value, fractionBits == 6 ? 65024f : 64512f);
    int exponent = Math.max(-14, Math.getExponent(v));
    int significand = (int) Math.rint(Math.scalb((double) v, fractionBits - exponent));
    return ((exponent + 14) << fractionBits) + significand;
  }

  private static int sharedExponent(float r, float g, float b) {
    r = Math.clamp(r, 0f, 65408f);
    g = Math.clamp(g, 0f, 65408f);
    b = Math.clamp(b, 0f, 65408f);
    float largest = Math.max(r, Math.max(g, b));
    int exponent = Math.max(0, 16 + Math.getExponent(largest));
    if (sharedMantissa(largest, exponent) == 512) {
      exponent++;
    }
    return (exponent << 27) | (sharedMantissa(b, exponent) << 18)
        | (sharedMantissa(g, exponent) << 9) | sharedMantissa(r, exponent);
  }

  private static int sharedMantissa(float v, int exponent) {
    return (int) Math.floor(Math.scalb((double) v, 24 - exponent) + 0.5);
  }
}
