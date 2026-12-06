package org.dynamisengine.texture.bc;

import org.dynamisengine.texture.ktx2.VkFormat;

/** Block compression families for low-dynamic-range textures. */
public enum BlockFormat {
  /** RGB565 endpoints with optional one-bit alpha. */
  BC1,
  /** RGB565 colour and explicit four-bit alpha. */
  BC2,
  /** RGB565 colour and interpolated alpha. */
  BC3,
  /** One interpolated component. */
  BC4,
  /** Two independent interpolated components. */
  BC5,
  /** Eight-mode BPTC colour and alpha. */
  BC7;

  static BlockFormat of(VkFormat format) {
    return switch (format) {
      case BC1_RGB_UNORM_BLOCK, BC1_RGB_SRGB_BLOCK,
          BC1_RGBA_UNORM_BLOCK, BC1_RGBA_SRGB_BLOCK -> BC1;
      case BC2_UNORM_BLOCK, BC2_SRGB_BLOCK -> BC2;
      case BC3_UNORM_BLOCK, BC3_SRGB_BLOCK -> BC3;
      case BC4_UNORM_BLOCK, BC4_SNORM_BLOCK -> BC4;
      case BC5_UNORM_BLOCK, BC5_SNORM_BLOCK -> BC5;
      case BC7_UNORM_BLOCK, BC7_SRGB_BLOCK -> BC7;
      default -> throw new IllegalArgumentException("expected compressed format: " + format);
    };
  }
}
