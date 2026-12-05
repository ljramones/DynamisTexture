package org.dynamisengine.texture.image;

/** Decoder resource ceilings.
 *
 * @param maxWidth maximum columns
 * @param maxHeight maximum rows
 * @param maxPixels maximum pixel count
 * @param maxDecodedBytes maximum pixel storage in bytes
 * @param maxMetadataBytes maximum metadata size in bytes
 * @param maxSourceBytes maximum stream source size in bytes
 */
public record DecodeLimits(int maxWidth, int maxHeight, long maxPixels, long maxDecodedBytes,
                           long maxMetadataBytes, long maxSourceBytes) {
  /** Standard limits for texture assets. */
  public static final DecodeLimits DEFAULT =
      new DecodeLimits(32768, 32768, 1L << 28, 2L << 30, 16L << 20, 1L << 30);

  /** Checks that all ceilings are positive. */
  public DecodeLimits {
    positive(maxWidth, "maxWidth");
    positive(maxHeight, "maxHeight");
    positive(maxPixels, "maxPixels");
    positive(maxDecodedBytes, "maxDecodedBytes");
    positive(maxMetadataBytes, "maxMetadataBytes");
    positive(maxSourceBytes, "maxSourceBytes");
  }

  private static void positive(long value, String name) {
    if (value <= 0) {
      throw new IllegalArgumentException(name + " must be positive");
    }
  }
}
