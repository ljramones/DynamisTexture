package org.dynamisengine.texture.ktx2;

import java.lang.foreign.MemorySegment;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Two-dimensional texture with level zero first and binary KTX key/value data.
 * Level views share storage with their owner. Metadata is copied on input and output.
 *
 * @param vkFormat raw Vulkan format value
 * @param width base width in texels
 * @param height base height in texels
 * @param levels read-only views in descending resolution
 * @param keyValues mapping from UTF-8 key to raw value bytes, including any terminator
 */
public record Ktx2Texture(int vkFormat, int width, int height, List<MemorySegment> levels,
    Map<String, byte[]> keyValues) {
  /** Checks extents and captures the supplied levels and metadata. */
  public Ktx2Texture {
    if (width <= 0 || height <= 0) {
      throw new IllegalArgumentException("width and height must be positive");
    }
    int maximum = 32 - Integer.numberOfLeadingZeros(Math.max(width, height));
    if (levels.isEmpty() || levels.size() > maximum) {
      throw new IllegalArgumentException("levels exceed the mip chain dimensions");
    }
    var known = VkFormat.fromValue(vkFormat);
    for (int i = 0; i < levels.size(); i++) {
      long length = levels.get(i).byteSize();
      if (length == 0 || known.isPresent() && !known.get().matchesLength(
          Math.max(1, width >> i), Math.max(1, height >> i), length)) {
        throw new IllegalArgumentException("invalid level length at index " + i);
      }
    }
    levels = levels.stream().map(MemorySegment::asReadOnly).toList();
    keyValues = copy(keyValues);
  }

  private static Map<String, byte[]> copy(Map<String, byte[]> input) {
    var result = new LinkedHashMap<String, byte[]>();
    input.forEach((k, v) -> result.put(k, v.clone()));
    return Map.copyOf(result);
  }

  /** Copies the stored metadata.
   *
   * @return independently owned key/value entries
   */
  @Override
  public Map<String, byte[]> keyValues() {
    return copy(keyValues);
  }

  /** Identifies formats supported by the writer.
   *
   * @return known format corresponding to the raw header value
   */
  public Optional<VkFormat> knownFormat() {
    return VkFormat.fromValue(vkFormat);
  }
}
