package org.dynamisengine.texture.ktx2;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.TreeMap;

/** Writes a deterministic two-dimensional KTX2 container with an uncompressed level index. */
public final class Ktx2Writer {
  private Ktx2Writer() {}

  /** Writes a texture and leaves the destination stream open.
   *
   * @param texture texture to store
   * @param destination caller-owned stream
   * @throws IOException on output failure
   */
  public static void write(Ktx2Texture texture, OutputStream destination) throws IOException {
    VkFormat format = texture.knownFormat().orElseThrow(
        () -> new IllegalArgumentException("vkFormat has no supported descriptor"));
    byte[] dfd = KtxLayout.descriptor(format);
    byte[] kvd = metadata(texture);
    int count = texture.levels().size();
    var header = KtxLayout.buffer(KtxLayout.HEADER + KtxLayout.INDEX_ENTRY * count);
    int dfdOffset = header.capacity();
    int kvdOffset = dfdOffset + dfd.length;
    header.put(KtxLayout.ID).putInt(format.value()).putInt(format.typeSize());
    header.putInt(texture.width()).putInt(texture.height()).putInt(0);
    header.putInt(0).putInt(1).putInt(count).putInt(0);
    header.putInt(dfdOffset).putInt(dfd.length).putInt(kvdOffset).putInt(kvd.length);
    header.putLong(0).putLong(0);

    long position = (long) kvdOffset + kvd.length;
    long[] offsets = new long[count];
    for (int i = count - 1; i >= 0; i--) {
      offsets[i] = KtxLayout.align(position, format.alignment());
      long size = texture.levels().get(i).byteSize();
      int index = KtxLayout.HEADER + KtxLayout.INDEX_ENTRY * i;
      header.putLong(index, offsets[i]).putLong(index + 8, size).putLong(index + 16, size);
      position = Math.addExact(offsets[i], size);
    }

    destination.write(header.array());
    destination.write(dfd);
    destination.write(kvd);
    position = (long) kvdOffset + kvd.length;
    byte[] padding = new byte[format.alignment()];
    byte[] buffer = new byte[65536];
    for (int i = count - 1; i >= 0; i--) {
      destination.write(padding, 0, (int) (offsets[i] - position));
      MemorySegment level = texture.levels().get(i);
      for (long copied = 0; copied < level.byteSize();) {
        int size = (int) Math.min(buffer.length, level.byteSize() - copied);
        MemorySegment.copy(level, ValueLayout.JAVA_BYTE, copied, buffer, 0, size);
        destination.write(buffer, 0, size);
        copied += size;
      }
      position = offsets[i] + level.byteSize();
    }
  }

  /** Replaces the destination after the complete container has been written.
   *
   * @param texture texture to store
   * @param destination output file
   * @throws IOException on output failure
   */
  public static void write(Ktx2Texture texture, Path destination) throws IOException {
    Path staged = Files.createTempFile(destination.toAbsolutePath().getParent(), ".ktx2-", ".tmp");
    try {
      try (var output = Files.newOutputStream(staged)) {
        write(texture, output);
      }
      try {
        Files.move(staged, destination, StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(staged, destination, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(staged);
    }
  }

  private static byte[] metadata(Ktx2Texture texture) {
    var entries = new TreeMap<byte[], byte[]>(Arrays::compareUnsigned);
    texture.keyValues().forEach((key, value) -> {
      byte[] bytes = key.getBytes(StandardCharsets.UTF_8);
      if (key.isEmpty() || key.indexOf(0) >= 0
          || !key.equals(new String(bytes, StandardCharsets.UTF_8))) {
        throw new IllegalArgumentException("keyValues contains an invalid UTF-8 key");
      }
      entries.put(bytes, value);
    });
    entries.putIfAbsent("KTXwriter".getBytes(StandardCharsets.UTF_8),
        "DynamisTexture\0".getBytes(StandardCharsets.UTF_8));
    var kvd = new ByteArrayOutputStream();
    entries.forEach((key, value) -> {
      int length = Math.addExact(key.length + 1, value.length);
      kvd.writeBytes(KtxLayout.buffer(4).putInt(length).array());
      kvd.writeBytes(key);
      kvd.write(0);
      kvd.writeBytes(value);
      while (kvd.size() % 4 != 0) {
        kvd.write(0);
      }
    });
    return kvd.toByteArray();
  }
}
