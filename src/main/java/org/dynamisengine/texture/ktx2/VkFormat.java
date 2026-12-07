package org.dynamisengine.texture.ktx2;

import java.util.Optional;

/** Vulkan formats for which the writer implements a Khronos basic data format descriptor. */
public enum VkFormat {
  /** R8G8B8A8 with unsigned normalized samples. */
  R8G8B8A8_UNORM(37, 1, 4, false),
  /** R8G8B8A8 with sRGB colour. */
  R8G8B8A8_SRGB(43, 1, 4, true),
  /** BC1_RGB with unsigned normalized samples. */
  BC1_RGB_UNORM_BLOCK(131, 128, 8, false),
  /** BC1_RGB with sRGB colour. */
  BC1_RGB_SRGB_BLOCK(132, 128, 8, true),
  /** BC1_RGBA with unsigned normalized samples. */
  BC1_RGBA_UNORM_BLOCK(133, 128, 8, false),
  /** BC1_RGBA with sRGB colour. */
  BC1_RGBA_SRGB_BLOCK(134, 128, 8, true),
  /** BC2 with unsigned normalized samples. */
  BC2_UNORM_BLOCK(135, 129, 16, false),
  /** BC2 with sRGB colour. */
  BC2_SRGB_BLOCK(136, 129, 16, true),
  /** BC3 with unsigned normalized samples. */
  BC3_UNORM_BLOCK(137, 130, 16, false),
  /** BC3 with sRGB colour. */
  BC3_SRGB_BLOCK(138, 130, 16, true),
  /** BC4 with unsigned normalized samples. */
  BC4_UNORM_BLOCK(139, 131, 8, false),
  /** BC4 with signed normalized samples. */
  BC4_SNORM_BLOCK(140, 131, 8, false),
  /** BC5 with unsigned normalized samples. */
  BC5_UNORM_BLOCK(141, 132, 16, false),
  /** BC5 with signed normalized samples. */
  BC5_SNORM_BLOCK(142, 132, 16, false),
  /** BC7 with unsigned normalized samples. */
  BC7_UNORM_BLOCK(145, 134, 16, false),
  /** BC7 with sRGB colour. */
  BC7_SRGB_BLOCK(146, 134, 16, true),
  /** Four linear binary16 components. */
  R16G16B16A16_SFLOAT(97, 1, 8, false),
  /** Four linear binary32 components. */
  R32G32B32A32_SFLOAT(109, 1, 16, false),
  /** Unsigned floating-point RGB packed into one 32-bit word. */
  B10G11R11_UFLOAT_PACK32(122, 1, 4, false),
  /** Three nine-bit mantissas with a shared five-bit exponent. */
  E5B9G9R9_UFLOAT_PACK32(123, 1, 4, false),
  /** BC6H block containing unsigned HDR colour. */
  BC6H_UFLOAT_BLOCK(143, 133, 16, false),
  /** BC6H block containing signed HDR colour. */
  BC6H_SFLOAT_BLOCK(144, 133, 16, false);

  private final int value;
  final int model;
  final boolean compressed;
  final boolean srgb;
  private final int bytes;

  VkFormat(int value, int model, int bytes, boolean srgb) {
    this.value = value;
    this.model = model;
    this.bytes = bytes;
    this.compressed = model != 1;
    this.srgb = srgb;
  }

  /** Provides the numeric Vulkan enumerant.
   *
   * @return value stored in the KTX2 header
   */
  public int value() {
    return value;
  }

  /** Identifies the transfer function used by the stored colour codes.
   *
   * @return true for sRGB colour
   */
  public boolean isSrgb() {
    return srgb;
  }

  /** Gives the storage extent of a single texel block.
   *
   * @return bytes per block, or per texel for uncompressed formats
   */
  public int blockBytes() {
    return bytes;
  }

  /** Looks up a raw Vulkan value.
   *
   * @param value raw format value
   * @return known format, if present
   */
  public static Optional<VkFormat> fromValue(int value) {
    for (var format : values()) {
      if (format.value == value) {
        return Optional.of(format);
      }
    }
    return Optional.empty();
  }

  int typeSize() {
    return switch (this) {
      case R16G16B16A16_SFLOAT -> 2;
      case R32G32B32A32_SFLOAT, B10G11R11_UFLOAT_PACK32, E5B9G9R9_UFLOAT_PACK32 -> 4;
      default -> 1;
    };
  }

  int alignment() {
    return bytes; // All supported block sizes are multiples of four.
  }

  boolean matchesLength(int width, int height, long length) {
    long columns = compressed ? (width + 3L) / 4 : width;
    long rows = compressed ? (height + 3L) / 4 : height;
    return length % alignment() == 0 && length / alignment() == columns * rows;
  }
}
