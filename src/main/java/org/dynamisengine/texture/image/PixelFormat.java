package org.dynamisengine.texture.image;

/** Interleaved component layout. Multi-byte components are little-endian. */
public enum PixelFormat {
  /** Eight-bit luminance. */
  R8_UNORM(1, 1),
  /** Eight-bit red and green. */
  RG8_UNORM(2, 1),
  /** Signed normalized eight-bit red. */
  R8_SNORM(1, 1),
  /** Signed normalized eight-bit red and green. */
  RG8_SNORM(2, 1),
  /** Eight-bit red, green and blue. */
  RGB8_UNORM(3, 1),
  /** Eight-bit red, green, blue and straight alpha. */
  RGBA8_UNORM(4, 1),
  /** Sixteen-bit luminance. */
  R16_UNORM(1, 2),
  /** Sixteen-bit red, green and blue. */
  RGB16_UNORM(3, 2),
  /** Sixteen-bit red, green, blue and straight alpha. */
  RGBA16_UNORM(4, 2),
  /** Binary32 red, green, blue and straight alpha. */
  RGBA32_SFLOAT(4, 4),
  /** Four signed little-endian int32 components with 24 fractional bits (one is 16777216). */
  RGBA32_Q24(4, 4),
  /** Binary16 red, green, blue and straight alpha. */
  RGBA16_SFLOAT(4, 2);

  private final int channels;
  private final int bytes;

  PixelFormat(int channels, int bytes) {
    this.channels = channels;
    this.bytes = bytes;
  }

  /** {@return component count per pixel} */
  public int channels() {
    return channels;
  }

  /** {@return byte width of one component} */
  public int bytesPerChannel() {
    return bytes;
  }

  /** {@return packed pixel size in bytes} */
  public int bytesPerPixel() {
    return channels * bytes;
  }

  /** {@return whether the last component is alpha} */
  public boolean hasAlpha() {
    return channels == 4;
  }

  /** Identifies signed normalized integer layouts.
   *
   * @return true for SNORM components
   */
  public boolean isSigned() {
    return this == R8_SNORM || this == RG8_SNORM;
  }

  /** {@return whether the components use IEEE floating point} */
  public boolean isFloat() {
    return this == RGBA32_SFLOAT || this == RGBA16_SFLOAT;
  }
}
