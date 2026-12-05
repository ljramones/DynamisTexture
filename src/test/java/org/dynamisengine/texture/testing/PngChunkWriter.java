package org.dynamisengine.texture.testing;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.io.IOException;

/** Test-only construction of PNG chunks from their wire fields. */
public final class PngChunkWriter {
  public record Chunk(String type, byte[] data) {}
  public static final byte[] SIGNATURE = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
  public static byte[] header(int w, int h, int depth, int type, int interlace) {
    return ByteBuffer.allocate(13).putInt(w).putInt(h).put((byte) depth).put((byte) type)
        .putShort((short) 0).put((byte) interlace).array();
  }
  public static byte[] zip(byte[] data) {
    var bytes = new ByteArrayOutputStream();
    try (var deflater = new Deflater(); var out = new DeflaterOutputStream(bytes, deflater)) {
      out.write(data);
    } catch (IOException e) { throw new AssertionError(e); }
    return bytes.toByteArray();
  }
  public static byte[] write(List<Chunk> chunks) {
    var out = new ByteArrayOutputStream();
    out.writeBytes(SIGNATURE);
    for (var c : chunks) {
      byte[] name = c.type.getBytes(StandardCharsets.ISO_8859_1);
      var crc = new CRC32();
      crc.update(name);
      crc.update(c.data);
      out.writeBytes(ByteBuffer.allocate(4).putInt(c.data.length).array());
      out.writeBytes(name);
      out.writeBytes(c.data);
      out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }
    return out.toByteArray();
  }
  public static byte[] gray(Chunk... extra) {
    return onePixel(0, new byte[] {0, 93}, extra);
  }

  public static byte[] rgb(Chunk... extra) {
    return onePixel(2, new byte[] {0, 17, 42, 93}, extra);
  }

  private static byte[] onePixel(int type, byte[] row, Chunk... extra) {
    var chunks = new ArrayList<Chunk>();
    chunks.add(new Chunk("IHDR", header(1, 1, 8, type, 0)));
    chunks.addAll(List.of(extra));
    chunks.add(new Chunk("IDAT", zip(row)));
    chunks.add(new Chunk("IEND", new byte[0]));
    return write(chunks);
  }
  public static List<Chunk> chunks(byte[] png) {
    var b = ByteBuffer.wrap(png);
    b.position(8);
    var result = new ArrayList<Chunk>();
    while (b.remaining() >= 12) {
      int size = b.getInt();
      byte[] name = new byte[4];
      b.get(name);
      byte[] data = new byte[size];
      b.get(data);
      result.add(new Chunk(new String(name, StandardCharsets.ISO_8859_1), data));
      b.getInt();
    }
    return result;
  }
}
