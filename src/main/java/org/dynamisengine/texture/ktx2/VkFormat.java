package org.dynamisengine.texture.ktx2;

import java.util.Optional;

/** Vulkan formats for which the writer implements a Khronos basic data format descriptor. */
public enum VkFormat {
  /** Four unsigned normalized eight-bit components. */
  R8G8B8A8_UNORM(37, false, false),
  /** Eight-bit sRGB colour and linear alpha. */
  R8G8B8A8_SRGB(43, false, true),
  /** Linear BC7 blocks. */
  BC7_UNORM_BLOCK(145, true, false),
  /** BC7 blocks with sRGB colour and linear alpha. */
  BC7_SRGB_BLOCK(146, true, true);

  private final int value;
  final boolean compressed;
  final boolean srgb;

  VkFormat(int value, boolean compressed, boolean srgb) {
    this.value = value;
    this.compressed = compressed;
    this.srgb = srgb;
  }

  /** Provides the integer used in the KTX2 header.
   *
   * @return Vulkan format value
   */
  public int value() {
    return value;
  }

  /** Looks up a raw Vulkan value.
   *
   * @param value raw format value
   * @return known format, if present
   */
  public static Optional<VkFormat> fromValue(int value) {
    return switch (value) {
      case 37 -> Optional.of(R8G8B8A8_UNORM);
      case 43 -> Optional.of(R8G8B8A8_SRGB);
      case 145 -> Optional.of(BC7_UNORM_BLOCK);
      case 146 -> Optional.of(BC7_SRGB_BLOCK);
      default -> Optional.empty();
    };
  }

  int alignment() {
    return compressed ? 16 : 4;
  }

  boolean matchesLength(int width, int height, long length) {
    long columns = compressed ? (width + 3L) / 4 : width;
    long rows = compressed ? (height + 3L) / 4 : height;
    return length % alignment() == 0 && length / alignment() == columns * rows;
  }
}
