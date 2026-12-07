package org.dynamisengine.texture.decode;

import java.io.IOException;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HexFormat;
import org.dynamisengine.texture.image.TextureFormatException;
import org.dynamisengine.texture.internal.hdr.RadianceDecoder;
import org.dynamisengine.texture.internal.png.PngDecoder;

/** Selects a decoder by its file signature. Caller-owned buffers and streams stay usable. */
public final class ImageDecoders {
  private ImageDecoders() {}

  /** Reads an image file.
   *
   * @param path input file
   * @param options decode policy
   * @return decoded pixels and metadata
   * @throws IOException on format or I/O failure
   */
  public static DecodedImage decode(Path path, DecodeOptions options) throws IOException {
    return decodeFile(path, path.toString(), options);
  }

  private static DecodedImage decodeFile(Path path, String sourceName, DecodeOptions options)
      throws IOException {
    try (var channel = FileChannel.open(path, StandardOpenOption.READ); var arena = Arena.ofConfined()) {
      long size = channel.size();
      var mapped = channel.map(FileChannel.MapMode.READ_ONLY, 0, size, arena);
      return decodeSegment(mapped, sourceName, options);
    }
  }

  /** Decodes the remaining bytes without changing the buffer position or byte order.
   *
   * @param input source bytes
   * @param sourceName diagnostic name
   * @param options decode policy
   * @return decoded pixels and metadata
   * @throws TextureFormatException on format or limit failure
   */
  public static DecodedImage decode(ByteBuffer input, String sourceName, DecodeOptions options)
      throws TextureFormatException {
    return decodeSegment(MemorySegment.ofBuffer(input), sourceName, options);
  }

  private static DecodedImage decodeSegment(MemorySegment bytes, String sourceName, DecodeOptions options)
      throws TextureFormatException {
    if (bytes.byteSize() >= 8 && bytes.get(ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.BIG_ENDIAN),
        0) == 0x89504e470d0a1a0aL) {
      return new PngDecoder(bytes, sourceName, options).decode();
    }
    if (RadianceDecoder.matches(bytes)) {
      return new RadianceDecoder(bytes, sourceName, options).decode();
    }
    byte[] prefix = bytes.asSlice(0, Math.min(8, bytes.byteSize())).toArray(ValueLayout.JAVA_BYTE);
    throw new TextureFormatException(TextureFormatException.Reason.UNSUPPORTED, sourceName, 0,
        "unknown signature [" + HexFormat.ofDelimiter(" ").formatHex(prefix) + "]");
  }

  /** Reads a bounded stream into confined native storage. Leaves the caller's stream open.
   *
   * @param input caller-owned source
   * @param sourceName diagnostic name
   * @param options decode policy
   * @return decoded pixels and metadata
   * @throws IOException on format, limit or I/O failure
   */
  public static DecodedImage decode(InputStream input, String sourceName, DecodeOptions options)
      throws IOException {
    long limit = options.limits().maxSourceBytes();
    byte[] block = new byte[16384];
    Arena arena = Arena.ofConfined();
    try {
      MemorySegment buffer = arena.allocate(Math.min(block.length, limit));
      long used = 0;
      while (true) {
        int request = (int) Math.min(block.length, Math.min(block.length, limit - used) + 1);
        int n = input.read(block, 0, request);
        if (n < 0) {
          return decodeSegment(buffer.asSlice(0, used), sourceName, options);
        }
        if (n > limit - used) {
          throw streamLimit(sourceName);
        }
        if (used + n > buffer.byteSize()) {
          long doubled = buffer.byteSize() + Math.min(buffer.byteSize(), limit - buffer.byteSize());
          Arena previous = arena;
          arena = Arena.ofConfined();
          try (previous) {
            MemorySegment grown = arena.allocate(doubled);
            MemorySegment.copy(buffer, 0, grown, 0, used);
            buffer = grown;
          }
        }
        MemorySegment.copy(block, 0, buffer, ValueLayout.JAVA_BYTE, used, n);
        used += n;
      }
    } finally {
      arena.close();
    }
  }

  private static TextureFormatException streamLimit(String source) {
    return new TextureFormatException(TextureFormatException.Reason.LIMIT_EXCEEDED,
        source, -1, "stream exceeds source size limit");
  }
}
