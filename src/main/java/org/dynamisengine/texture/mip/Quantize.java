package org.dynamisengine.texture.mip;

import java.lang.foreign.ValueLayout;
import java.util.ArrayList;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;

/** Conversion from linear working levels to packed eight-bit RGBA. */
public final class Quantize {
  private Quantize() {}

  /** Encodes colour using the requested transfer function and keeps alpha linear.
   *
   * @param chain linear RGBA32_Q24 mip levels
   * @param target colour space for the quantized levels
   * @return new levels in the chain's allocator
   */
  public static MipChain toRgba8(MipChain chain, ColorSpace target) {
    if (target == null) {
      throw new IllegalArgumentException("target is required");
    }
    var levels = new ArrayList<Image>();
    for (Image level : chain.levels()) {
      if (level.format() != PixelFormat.RGBA32_Q24 || level.colorSpace() != ColorSpace.LINEAR) {
        throw new IllegalArgumentException("chain must contain linear RGBA32_Q24 levels");
      }
      long stride = level.width() * 4L;
      var output = chain.allocator().allocate(stride * level.height(), 1);
      for (int y = 0; y < level.height(); y++) {
        for (long c = 0; c < stride; c++) {
          int value = level.pixels().get(IntegerPixels.Q24, y * level.rowStride() + 4 * c);
          int code = target == ColorSpace.SRGB && c % 4 < 3
              ? IntegerPixels.srgb8(value) : IntegerPixels.unorm8(value);
          output.set(ValueLayout.JAVA_BYTE, y * stride + c, (byte) code);
        }
      }
      levels.add(new Image(level.width(), level.height(), PixelFormat.RGBA8_UNORM, target,
          stride, output));
    }
    return new MipChain(levels, chain.allocator());
  }
}
