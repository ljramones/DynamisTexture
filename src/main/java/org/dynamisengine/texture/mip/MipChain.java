package org.dynamisengine.texture.mip;

import java.lang.foreign.SegmentAllocator;
import java.util.List;
import org.dynamisengine.texture.image.Image;

/** Ordered image levels starting at full resolution.
 * The LDR generator uses linear RGBA32_Q24. The HDR generator uses linear RGBA32_SFLOAT.
 *
 * @param levels immutable list of image views
 * @param allocator owner of the level storage, also used for quantization
 */
public record MipChain(List<Image> levels, SegmentAllocator allocator) {
  /** Takes a snapshot of the level list. */
  public MipChain {
    levels = List.copyOf(levels);
    if (levels.isEmpty() || allocator == null) {
      throw new IllegalArgumentException("levels and allocator are required");
    }
  }
}
