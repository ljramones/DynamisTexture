package org.dynamisengine.texture.image;

import java.lang.foreign.MemorySegment;
import java.util.Objects;

/**
 * A read-only view of interleaved rows. The storage owner controls its lifetime.
 *
 * @param width pixels per row
 * @param height row count
 * @param format component layout
 * @param colorSpace colour transfer function
 * @param rowStride byte distance between successive rows
 * @param pixels storage starting at the first pixel
 */
public record Image(int width, int height, PixelFormat format, ColorSpace colorSpace,
                    long rowStride, MemorySegment pixels) {
  /** Validates the extent of every row and exposes a read-only view.
   *
   * @throws IllegalArgumentException if the dimensions, stride or extent are invalid
   */
  public Image {
    if (width <= 0) {
      throw new IllegalArgumentException("width must be positive");
    }
    if (height <= 0) {
      throw new IllegalArgumentException("height must be positive");
    }
    Objects.requireNonNull(format);
    Objects.requireNonNull(colorSpace);
    long rowBytes = (long) width * format.bytesPerPixel();
    if (rowStride < rowBytes) {
      throw new IllegalArgumentException("rowStride too small");
    }
    if (pixels.byteSize() < rowBytes || height - 1L > (pixels.byteSize() - rowBytes) / rowStride) {
      throw new IllegalArgumentException("pixels do not cover every row");
    }
    pixels = pixels.asReadOnly();
  }

  /** Shares the stored samples with another colour interpretation.
   *
   * @param space new transfer function
   * @return relabelled image
   */
  public Image withColorSpace(ColorSpace space) {
    return new Image(width, height, format, space, rowStride, pixels);
  }
}
