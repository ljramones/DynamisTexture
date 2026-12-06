package org.dynamisengine.texture.mip;

import java.lang.foreign.ValueLayout;
import java.util.ArrayList;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;

/** Conversion from linear Q24 levels to packed eight-bit R, RG and RGBA surfaces. */
public final class Quantize {
  private Quantize() {}

  /** Encodes colour using the requested transfer function and keeps alpha linear.
   *
   * @param chain linear RGBA32_Q24 mip levels
   * @param target colour space for the quantized levels
   * @return new levels in the chain's allocator
   */
  public static MipChain toRgba8(MipChain chain, ColorSpace target) {
    return to8(chain, PixelFormat.RGBA8_UNORM, target);
  }

  /** Packs channels in order from linear Q24 levels. Scalar and RG targets require linear transfer.
   *
   * @param chain linear Q24 mip levels
   * @param layout R8 or RG8 (UNORM or SNORM), or RGBA8_UNORM
   * @param target output transfer
   * @return quantized levels owned by the chain's allocator
   */
  public static MipChain to8(MipChain chain, PixelFormat layout, ColorSpace target) {
    if (layout != PixelFormat.RGBA8_UNORM && layout != PixelFormat.R8_UNORM
        && layout != PixelFormat.RG8_UNORM && layout != PixelFormat.R8_SNORM
        && layout != PixelFormat.RG8_SNORM) {
      throw new IllegalArgumentException("unsupported quantization target: " + layout);
    }
    if (layout != PixelFormat.RGBA8_UNORM && target != ColorSpace.LINEAR) {
      throw new IllegalArgumentException(layout + " requires linear transfer");
    }
    return pack(chain, layout, target, -1);
  }

  /** Packs RGBA8 with binary alpha selected from the working alpha before eight-bit rounding.
   *
   * @param chain linear Q24 mip levels
   * @param target output colour transfer
   * @param threshold minimum opaque alpha, in Q24 units from zero through 2^24
   * @return quantized levels owned by the chain's allocator
   */
  public static MipChain toCutoutRgba8(MipChain chain, ColorSpace target, int threshold) {
    if (threshold < 0 || threshold > IntegerPixels.UNIT) {
      throw new IllegalArgumentException("threshold outside Q24 unit interval");
    }
    return pack(chain, PixelFormat.RGBA8_UNORM, target, threshold);
  }

  private static MipChain pack(MipChain chain, PixelFormat layout, ColorSpace target,
      int threshold) {
    if (target == null) {
      throw new IllegalArgumentException("target is required");
    }
    var levels = new ArrayList<Image>();
    for (Image level : chain.levels()) {
      if (level.format() != PixelFormat.RGBA32_Q24 || level.colorSpace() != ColorSpace.LINEAR) {
        throw new IllegalArgumentException("chain must contain linear RGBA32_Q24 levels");
      }
      int channels = layout.channels();
      long stride = (long) level.width() * channels;
      var output = chain.allocator().allocate(stride * level.height(), 1);
      for (int y = 0; y < level.height(); y++) {
        for (int x = 0; x < level.width(); x++) {
          long src = y * level.rowStride() + 16L * x;
          long dst = y * stride + (long) channels * x;
          for (int c = 0; c < channels; c++) {
            int value = level.pixels().get(IntegerPixels.Q24, src + 4L * c);
            int code;
            if (c == 3 && threshold >= 0) {
              code = value >= threshold ? 255 : 0;
            } else if (layout.isSigned()) {
              code = IntegerPixels.snorm8(value);
            } else {
              code = target == ColorSpace.SRGB && c < 3
                  ? IntegerPixels.srgb8(value) : IntegerPixels.unorm8(value);
            }
            output.set(ValueLayout.JAVA_BYTE, dst + c, (byte) code);
          }
        }
      }
      levels.add(new Image(level.width(), level.height(), layout, target,
          stride, output));
    }
    return new MipChain(levels, chain.allocator());
  }
}
