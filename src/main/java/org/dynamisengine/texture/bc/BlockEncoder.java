package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;
import java.util.Objects;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Encodes independent block-compressed levels from stored texel values. */
public final class BlockEncoder {
  private BlockEncoder() {}

  /** Selects the Vulkan format from the source layout, transfer and alpha contract.
   *
   * @param format block compression family
   * @param image source image
   * @param policy alpha treatment
   * @return the encoded level's Vulkan format
   * @throws IllegalArgumentException for an incompatible pixel format or transfer
   */
  public static VkFormat vkFormat(BlockFormat format, Image image, AlphaPolicy policy) {
    Objects.requireNonNull(policy);
    PixelFormat pixels = image.format();
    boolean srgb = image.colorSpace() == ColorSpace.SRGB;
    PixelFormat expected = switch (format) {
      case BC6H_UFLOAT, BC6H_SFLOAT -> PixelFormat.RGBA16_SFLOAT;
      case BC4 -> pixels.isSigned() ? PixelFormat.R8_SNORM : PixelFormat.R8_UNORM;
      case BC5 -> pixels.isSigned() ? PixelFormat.RG8_SNORM : PixelFormat.RG8_UNORM;
      default -> PixelFormat.RGBA8_UNORM;
    };
    if (pixels != expected || (srgb && (format == BlockFormat.BC4 || format == BlockFormat.BC5
        || expected == PixelFormat.RGBA16_SFLOAT))) {
      throw new IllegalArgumentException(format + " cannot encode " + pixels
          + " in " + image.colorSpace());
    }
    return switch (format) {
      case BC1 -> policy == AlphaPolicy.NONE
          ? (srgb ? VkFormat.BC1_RGB_SRGB_BLOCK : VkFormat.BC1_RGB_UNORM_BLOCK)
          : (srgb ? VkFormat.BC1_RGBA_SRGB_BLOCK : VkFormat.BC1_RGBA_UNORM_BLOCK);
      case BC2 -> srgb ? VkFormat.BC2_SRGB_BLOCK : VkFormat.BC2_UNORM_BLOCK;
      case BC3 -> srgb ? VkFormat.BC3_SRGB_BLOCK : VkFormat.BC3_UNORM_BLOCK;
      case BC4 -> pixels.isSigned() ? VkFormat.BC4_SNORM_BLOCK : VkFormat.BC4_UNORM_BLOCK;
      case BC5 -> pixels.isSigned() ? VkFormat.BC5_SNORM_BLOCK : VkFormat.BC5_UNORM_BLOCK;
      case BC6H_UFLOAT -> VkFormat.BC6H_UFLOAT_BLOCK;
      case BC6H_SFLOAT -> VkFormat.BC6H_SFLOAT_BLOCK;
      case BC7 -> srgb ? VkFormat.BC7_SRGB_BLOCK : VkFormat.BC7_UNORM_BLOCK;
    };
  }

  /** Encodes an image, excluding padding texels from the search.
   *
   * @param image source samples in their stored colour space
   * @param format compression family
   * @param settings search and worker budget
   * @return read-only row-major blocks
   * @throws IllegalArgumentException if the image conflicts with the format or alpha policy
   */
  public static MemorySegment encode(Image image, BlockFormat format, BlockSettings settings) {
    var vk = vkFormat(format, image, settings.alphaPolicy());
    if (format == BlockFormat.BC6H_UFLOAT || format == BlockFormat.BC6H_SFLOAT) {
      org.dynamisengine.texture.image.Images.requireFinite(image);
      return BlockDriver.encode(image, 16, settings.parallelism(),
          () -> new Bc6Search(settings.quality(), format == BlockFormat.BC6H_SFLOAT));
    }
    if (format == BlockFormat.BC4 || format == BlockFormat.BC5) {
      return BlockDriver.encode(image, vk.blockBytes(), settings.parallelism(),
          () -> new ScalarSearch(settings.quality(), image.format().isSigned(),
              image.format().channels()));
    }
    return BlockDriver.encode(image, vk.blockBytes(), settings.parallelism(),
        () -> format == BlockFormat.BC7 ? new BlockSearch(settings)
            : new ColourSearch(format, settings));
  }
}
