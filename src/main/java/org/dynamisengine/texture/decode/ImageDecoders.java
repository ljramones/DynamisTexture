package org.dynamisengine.texture.decode;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HexFormat;
import org.dynamisengine.texture.image.TextureFormatException;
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
    byte[] prefix = bytes.asSlice(0, Math.min(8, bytes.byteSize())).toArray(ValueLayout.JAVA_BYTE);
    throw new TextureFormatException(TextureFormatException.Reason.UNSUPPORTED, sourceName, 0,
        "unknown signature [" + HexFormat.ofDelimiter(" ").formatHex(prefix) + "]");
  }

  /** Reads a bounded stream. Larger inputs are spooled to limit heap use. Leaves the stream open.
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
    int initial = (int) Math.min(16384L, limit);
    byte[] buffer = input.readNBytes(initial);
    if (buffer.length < initial) {
      return decode(ByteBuffer.wrap(buffer), sourceName, options);
    }
    int extra = input.read();
    if (extra < 0) {
      return decode(ByteBuffer.wrap(buffer), sourceName, options);
    }
    long total = (long) buffer.length + 1;
    if (total > limit) {
      throw streamLimit(sourceName);
    }
    Path temp = Files.createTempFile("dynamis-texture-", ".png");
    try {
      try (OutputStream out = Files.newOutputStream(temp)) {
        out.write(buffer);
        out.write(extra);
        int count;
        while ((count = input.read(buffer, 0, (int) Math.min(buffer.length,
            Math.min(Integer.MAX_VALUE, limit - total) + 1))) != -1) {
          if (count > limit - total) {
            throw streamLimit(sourceName);
          }
          total += count;
          out.write(buffer, 0, count);
        }
      }
      return decodeFile(temp, sourceName, options);
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  private static TextureFormatException streamLimit(String source) {
    return new TextureFormatException(TextureFormatException.Reason.LIMIT_EXCEEDED,
        source, -1, "stream exceeds source size limit");
  }
}
