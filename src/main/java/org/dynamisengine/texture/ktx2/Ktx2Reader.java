package org.dynamisengine.texture.ktx2;

import static org.dynamisengine.texture.image.TextureFormatException.Reason.LIMIT_EXCEEDED;
import static org.dynamisengine.texture.image.TextureFormatException.Reason.MALFORMED;
import static org.dynamisengine.texture.image.TextureFormatException.Reason.UNSUPPORTED;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.dynamisengine.texture.image.DecodeLimits;
import org.dynamisengine.texture.image.TextureFormatException;

/** Reads the KTX2 index and exposes read-only level slices with the lifetime of the source. */
public final class Ktx2Reader {
  private static final ValueLayout.OfInt INT =
      ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final ValueLayout.OfLong LONG =
      ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final ValueLayout.OfShort SHORT =
      ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private final MemorySegment bytes;
  private final String source;
  private final DecodeLimits limits;

  private Ktx2Reader(MemorySegment bytes, String source, DecodeLimits limits) {
    this.bytes = bytes;
    this.source = source;
    this.limits = limits;
  }

  /** Maps a file into the supplied arena.
   *
   * @param path source container
   * @param arena lifetime of the mapped levels
   * @return texture with zero-copy level views
   * @throws IOException on format or I/O failure
   */
  public static Ktx2Texture read(Path path, Arena arena) throws IOException {
    try (var channel = FileChannel.open(path, StandardOpenOption.READ)) {
      var mapping = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size(), arena);
      return new Ktx2Reader(mapping, path.toString(), DecodeLimits.DEFAULT).parse();
    }
  }

  /** Reads from the remaining buffer without moving its position.
   *
   * @param buffer source bytes
   * @param sourceName diagnostic identifier
   * @return texture sharing the buffer's storage
   * @throws TextureFormatException on format or resource limit failure
   */
  public static Ktx2Texture read(ByteBuffer buffer, String sourceName)
      throws TextureFormatException {
    return read(buffer, sourceName, DecodeLimits.DEFAULT);
  }

  /** Reads a buffer with explicit dimension, pixel, level-byte and metadata limits.
   *
   * @param buffer source bytes
   * @param sourceName diagnostic identifier
   * @param limits resource ceilings
   * @return parsed texture
   * @throws TextureFormatException on format or resource limit failure
   */
  public static Ktx2Texture read(ByteBuffer buffer, String sourceName, DecodeLimits limits)
      throws TextureFormatException {
    return new Ktx2Reader(MemorySegment.ofBuffer(buffer), sourceName, limits).parse();
  }

  private long u32(long offset) {
    return Integer.toUnsignedLong(bytes.get(INT, offset));
  }

  private TextureFormatException malformed(long offset, String detail) {
    return new TextureFormatException(MALFORMED, source, offset, detail);
  }

  private void extent(long offset, long size, long field, String name)
      throws TextureFormatException {
    if (offset < 0 || size < 0 || offset > bytes.byteSize() || size > bytes.byteSize() - offset) {
      throw malformed(field, name + " extends outside file");
    }
  }

  private Ktx2Texture parse() throws TextureFormatException {
    extent(0, KtxLayout.HEADER, 0, "header");
    for (int i = 0; i < KtxLayout.ID.length; i++) {
      if (bytes.get(ValueLayout.JAVA_BYTE, i) != KtxLayout.ID[i]) {
        throw malformed(i, "invalid KTX2 identifier");
      }
    }
    long width = u32(20);
    long height = u32(24);
    if (width == 0) {
      throw malformed(20, "zero width");
    }
    if (height == 0 || u32(28) != 0 || u32(32) > 1 || u32(36) > 1) {
      throw new TextureFormatException(UNSUPPORTED, source, 24, "expected a single 2D surface");
    }
    if (u32(36) == 0) {
      throw malformed(36, "zero face count");
    }
    if (u32(44) != 0) {
      throw new TextureFormatException(UNSUPPORTED, source, 44, "unsupported supercompression");
    }
    if (bytes.get(LONG, 64) != 0 || bytes.get(LONG, 72) != 0) {
      throw malformed(64, "unexpected supercompression global data");
    }
    if (width > limits.maxWidth() || height > limits.maxHeight()
        || width * height > limits.maxPixels()) {
      throw new TextureFormatException(LIMIT_EXCEEDED, source, 20, "texture dimensions");
    }
    int vk = bytes.get(INT, 12);
    var known = VkFormat.fromValue(vk);
    if (known.isPresent() && u32(16) != known.get().typeSize()) {
      throw malformed(16, "invalid typeSize for format");
    }
    long declared = u32(40);
    if (declared > 64 - Long.numberOfLeadingZeros(Math.max(width, height))) {
      throw malformed(40, "too many mip levels");
    }
    if (declared == 0 && known.isPresent() && known.get().compressed) {
      throw malformed(40, "runtime mip generation on compressed format");
    }
    int count = (int) Math.max(1, declared);
    long indexEnd = KtxLayout.HEADER + (long) count * KtxLayout.INDEX_ENTRY;
    extent(0, indexEnd, 40, "level index");
    long dfd = u32(48);
    long dfdBytes = u32(52);
    long kvd = u32(56);
    long kvdBytes = u32(60);
    extent(dfd, dfdBytes, 48, "DFD");
    if (dfd < indexEnd || dfd % 4 != 0) {
      throw malformed(48, "DFD offset overlaps index or is unaligned");
    }
    long dataStart = dfd + dfdBytes;
    if (kvdBytes != 0) {
      extent(kvd, kvdBytes, 56, "key/value data");
      if (kvd < dataStart || kvd % 4 != 0) {
        throw malformed(56, "invalid key/value offset");
      }
      dataStart = kvd + kvdBytes;
    } else if (kvd != 0) {
      throw malformed(56, "empty key/value data has an offset");
    }
    if (dfdBytes + kvdBytes > limits.maxMetadataBytes() || kvdBytes > Integer.MAX_VALUE) {
      throw new TextureFormatException(LIMIT_EXCEEDED, source, 52, "metadata byte limit");
    }
    descriptor(dfd, dfdBytes);
    var levels = new ArrayList<MemorySegment>(count);
    long previous = bytes.byteSize();
    for (int i = 0; i < count; i++) {
      long entry = KtxLayout.HEADER + (long) i * KtxLayout.INDEX_ENTRY;
      long start = bytes.get(LONG, entry);
      long length = bytes.get(LONG, entry + 8);
      extent(start, length, entry, "level");
      if (length == 0 || bytes.get(LONG, entry + 16) != length) {
        throw malformed(entry + 8, "invalid uncompressed level length");
      }
      if (start < dataStart || start + length > previous) {
        throw malformed(entry, "levels overlap metadata, overlap each other or are out of order");
      }
      if (start % known.map(VkFormat::alignment).orElse(4) != 0) {
        throw malformed(entry, "misaligned level");
      }
      if (known.isPresent()) {
        VkFormat format = known.get();
        if (!format.matchesLength((int) Math.max(1, width >> i),
            (int) Math.max(1, height >> i), length)) {
          throw malformed(entry + 8, "level length differs from format extent");
        }
      }
      if (length > limits.maxDecodedBytes()) {
        throw new TextureFormatException(LIMIT_EXCEEDED, source, entry + 8, "level byte limit");
      }
      levels.add(bytes.asSlice(start, length));
      previous = start;
    }
    return new Ktx2Texture(vk, (int) width, (int) height, levels, metadata(kvd, kvdBytes));
  }

  private void descriptor(long start, long size) throws TextureFormatException {
    if (size < 28 || u32(start) != size) {
      throw malformed(start, "invalid DFD total size");
    }
    long end = start + size;
    for (long at = start + 4; at < end;) {
      if (end - at < 8) {
        throw malformed(at, "short DFD block header");
      }
      int length = Short.toUnsignedInt(bytes.get(SHORT, at + 6));
      if (length < 8 || length % 4 != 0 || length > end - at) {
        throw malformed(at + 6, "invalid DFD block length");
      }
      if (at == start + 4 && (u32(at) != 0 || length < 24 || (length - 24) % 16 != 0)) {
        throw malformed(at, "invalid basic DFD block");
      }
      at += length;
    }
  }

  private Map<String, byte[]> metadata(long start, long size) throws TextureFormatException {
    var result = new LinkedHashMap<String, byte[]>();
    long end = start + size;
    byte[] previous = null;
    for (long at = start; at < end;) {
      if (end - at < 4) {
        throw malformed(at, "truncated key/value length");
      }
      long length = u32(at);
      if (length < 2 || length > end - at - 4) {
        throw malformed(at, "key/value length exceeds section");
      }
      long data = at + 4;
      long next = data + KtxLayout.align(length, 4);
      if (next > end) {
        throw malformed(at, "truncated key/value padding");
      }
      for (long pad = data + length; pad < next; pad++) {
        if (bytes.get(ValueLayout.JAVA_BYTE, pad) != 0) {
          throw malformed(pad, "nonzero key/value padding");
        }
      }
      long terminator = data;
      while (terminator < data + length && bytes.get(ValueLayout.JAVA_BYTE, terminator) != 0) {
        terminator++;
      }
      if (terminator == data || terminator == data + length) {
        throw malformed(data, "empty or unterminated key");
      }
      byte[] key = bytes.asSlice(data, terminator - data).toArray(ValueLayout.JAVA_BYTE);
      if (previous != null && Arrays.compareUnsigned(previous, key) >= 0) {
        throw malformed(data, "duplicate or unsorted key");
      }
      try {
        String name = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(key)).toString();
        result.put(name, bytes.asSlice(terminator + 1, data + length - terminator - 1)
            .toArray(ValueLayout.JAVA_BYTE));
      } catch (CharacterCodingException e) {
        throw malformed(data, "invalid UTF-8 key");
      }
      previous = key;
      at = next;
    }
    return result;
  }
}
