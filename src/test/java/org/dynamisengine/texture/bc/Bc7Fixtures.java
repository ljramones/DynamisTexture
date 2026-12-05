package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;

final class Bc7Fixtures {
  static final Path ROOT = Path.of("src/test/resources/fixtures");
  static final ValueLayout.OfByte BYTE = ValueLayout.JAVA_BYTE;

  private Bc7Fixtures() {}

  static Image crop(String name) throws Exception {
    return png(name.equals("cutout") ? ROOT.resolve("mip/plant-leaves.png")
        : ROOT.resolve("bc7/" + name + ".png"));
  }

  static Image png(Path path) throws Exception {
    var img = ImageDecoders.decode(path, DecodeOptions.defaults().colorSpace(ColorSpace.LINEAR))
        .image();
    if (img.format() == PixelFormat.RGBA8_UNORM) {
      return img;
    }
    if (img.format() != PixelFormat.RGB8_UNORM && img.format() != PixelFormat.R8_UNORM) {
      throw new IllegalArgumentException("unexpected fixture precision");
    }
    int channels = img.format().channels();
    byte[] rgba = new byte[img.width() * img.height() * 4];
    for (int i = 0; i < rgba.length / 4; i++) {
      for (int c = 0; c < 3; c++) {
        rgba[4 * i + c] = img.pixels().get(BYTE, (long) i * channels + (channels == 1 ? 0 : c));
      }
      rgba[4 * i + 3] = (byte) 255;
    }
    return image(img.width(), img.height(), rgba);
  }

  static Image reference(String name) throws Exception {
    Image color = png(ROOT.resolve("bc7/" + name + "-decoded.png"));
    Image alpha = png(ROOT.resolve("bc7/" + name + "-decoded_alpha.png"));
    if (color.width() != alpha.width() || color.height() != alpha.height()) {
      throw new IllegalArgumentException("reference plane extent mismatch");
    }
    byte[] bytes = color.pixels().toArray(BYTE);
    for (int i = 0; i < bytes.length; i += 4) {
      bytes[i + 3] = alpha.pixels().get(BYTE, i);
    }
    return image(color.width(), color.height(), bytes);
  }

  static Image image(int w, int h, byte[] rgba) {
    return new Image(w, h, PixelFormat.RGBA8_UNORM, ColorSpace.LINEAR, 4L * w,
        MemorySegment.ofArray(rgba));
  }

  static MemorySegment dds(String name, int width, int height) throws Exception {
    byte[] data = Files.readAllBytes(ROOT.resolve("bc7/" + name + ".dds"));
    var header = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    int size = 16 * Math.ceilDiv(width, 4) * Math.ceilDiv(height, 4);
    if (data.length != 148 + size || header.getInt(0) != 0x20534444 || header.getInt(4) != 124
        || header.getInt(12) != height || header.getInt(16) != width || header.getInt(76) != 32
        || header.getInt(84) != 0x30315844 || header.getInt(128) != 98
        || header.getInt(132) != 3 || header.getInt(140) != 1) {
      throw new IllegalArgumentException(name + ": expected a single BC7_UNORM DX10 surface");
    }
    return MemorySegment.ofArray(data).asSlice(148);
  }

  static String sha(MemorySegment data) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
        .digest(data.toArray(BYTE)));
  }

  static double psnr(Image source, Image decoded) {
    long sum = 0;
    for (long i = 0; i < source.pixels().byteSize(); i += 4) {
      for (int c = 0; c < 3; c++) {
        int d = (source.pixels().get(BYTE, i + c) & 255) - (decoded.pixels().get(BYTE, i + c) & 255);
        sum += d * d;
      }
    }
    return 10 * StrictMath.log10(65025.0 * source.width() * source.height() * 3 / sum);
  }

  static Image synthetic() throws Exception {
    // Legal blocks exercise many different endpoint lines and partition shapes.
    byte[] blocks = new byte[16 * 32 * 8];
    new Random(42).nextBytes(blocks);
    for (int i = 0; i < blocks.length / 16; i++) {
      int mode = i % 8;
      blocks[16 * i] = (byte) ((blocks[16 * i] & (-2 << mode)) | (1 << mode));
    }
    return Bc7Decoder.decode(MemorySegment.ofArray(blocks), 128, 32, ColorSpace.LINEAR);
  }
}
