package org.dynamisengine.texture.decode;

import java.lang.foreign.Arena;
import java.lang.foreign.SegmentAllocator;
import java.util.Optional;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.DecodeLimits;

/** Policy for decoding a source.
 *
 * @param limits resource limits
 * @param colorSpaceOverride forced interpretation of colour channels, when present
 * @param allocator pixel storage allocator
 */
public record DecodeOptions(DecodeLimits limits, Optional<ColorSpace> colorSpaceOverride,
                            SegmentAllocator allocator) {
  /** Checks all settings before decoding. */
  public DecodeOptions {
    if (limits == null) {
      throw new IllegalArgumentException("limits missing");
    }
    if (colorSpaceOverride == null) {
      throw new IllegalArgumentException("colorSpaceOverride missing");
    }
    if (allocator == null) {
      throw new IllegalArgumentException("allocator missing");
    }
  }

  /** {@return standard limits with automatic pixel lifetime and source colour resolution} */
  public static DecodeOptions defaults() {
    return new DecodeOptions(DecodeLimits.DEFAULT, Optional.empty(), Arena.ofAuto());
  }

  /** Forces a colour interpretation while preserving the remaining options.
   *
   * @param space forced transfer function
   * @return updated options
   */
  public DecodeOptions colorSpace(ColorSpace space) {
    if (space == null) {
      throw new IllegalArgumentException("colorSpace missing");
    }
    return new DecodeOptions(limits, Optional.of(space), allocator);
  }
}
