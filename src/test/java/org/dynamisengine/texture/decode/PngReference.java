package org.dynamisengine.texture.decode;

import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.util.zip.InflaterInputStream;
import org.dynamisengine.texture.testing.PngChunkWriter;
import org.dynamisengine.texture.image.*;

/** Independent canonicalization at each decoder's native sample depth. */
final class PngReference {
  static final Path ROOT = Path.of("src/test/resources/fixtures");
  static final Path SUITE = ROOT.resolve("pngsuite");
  static final DecodeOptions LINEAR = DecodeOptions.defaults().colorSpace(ColorSpace.LINEAR);

  static List<Path> files(boolean corrupt) throws Exception {
    try (var paths = Files.list(SUITE)) {
      return paths.filter(p -> p.toString().endsWith(".png"))
          .filter(p -> p.getFileName().toString().startsWith("x") == corrupt).sorted().toList();
    }
  }

  static byte[] canonical(BufferedImage image) {
    var out = ByteBuffer.allocate(image.getWidth() * image.getHeight() * 8);
    var raster = image.getRaster();
    var model = image.getColorModel();
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        if (model instanceof IndexColorModel palette) {
          int index = raster.getSample(x, y, 0);
          for (int code : new int[] {palette.getRed(index), palette.getGreen(index),
              palette.getBlue(index), palette.getAlpha(index)}) { out.putShort((short) (257 * code)); }
        } else {
          for (int c = 0; c < 4; c++) {
            int band = c == 3 ? model.getNumColorComponents() : model.getNumColorComponents() == 1 ? 0 : c;
            int value = 65535;
            if (c < 3 || model.hasAlpha()) {
              int bits = raster.getSampleModel().getSampleSize(band);
              value = (int) (raster.getSample(x, y, band) * 65535L / ((1 << bits) - 1));
            }
            out.putShort((short) value);
          }
        }
      }
    }
    return out.array();
  }

  static byte[] canonical(Image image) {
    var out = ByteBuffer.allocate(image.width() * image.height() * 8);
    var le = ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    PixelFormat format = image.format();
    for (int y = 0; y < image.height(); y++) {
      for (int x = 0; x < image.width(); x++) {
        long base = y * image.rowStride() + (long) x * format.bytesPerPixel();
        for (int c = 0; c < 4; c++) {
          int value = 65535;
          if (c != 3 || format.hasAlpha()) {
            int channel = format.channels() == 1 ? 0 : c;
            value = format.bytesPerChannel() == 1
                ? 257 * (image.pixels().get(ValueLayout.JAVA_BYTE, base + channel) & 255)
                : image.pixels().get(le, base + channel * 2L) & 65535;
          }
          out.putShort((short) value);
        }
      }
    }
    return out.array();
  }

  static String hash(byte[] bytes) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
  }

  // PNG Third Edition, tRNS ("Transparency information", #11tRNS) and "Sample depth
  // scaling". On tbbn0g04.png JDK 25 ImageIO expands gray 15 to 255 but misses its
  // transparency key 0x000f. This fixture contains only unfiltered, 4-bit gray rows.
  static byte[] expected(Path file, byte[] imageIo) throws Exception {
    if (!file.getFileName().toString().equals("tbbn0g04.png")) { return imageIo; }
    var chunks = PngChunkWriter.chunks(Files.readAllBytes(file));
    var key = chunks.stream().filter(c -> c.type().equals("tRNS")).findFirst().orElseThrow().data();
    if (!Arrays.equals(key, new byte[] {0, 15})) { throw new AssertionError("fixture key"); }
    var data = chunks.stream().filter(c -> c.type().equals("IDAT")).findFirst().orElseThrow().data();
    var out = ByteBuffer.allocate(32 * 32 * 8);
    try (var raw = new InflaterInputStream(new ByteArrayInputStream(data))) {
      for (int y = 0; y < 32; y++) {
        if (raw.read() != 0) { throw new AssertionError("fixture filter"); }
        for (int pair = 0; pair < 16; pair++) {
          int packed = raw.read();
          if (packed < 0) { throw new AssertionError("fixture scanline"); }
          for (int value : new int[] {packed >>> 4, packed & 15}) {
            short gray = (short) (value * 0x1111);
            out.putShort(gray).putShort(gray).putShort(gray).putShort((short) (value == 15 ? 0 : 65535));
          }
        }
      }
      if (raw.read() != -1) { throw new AssertionError("extra fixture rows"); }
    }
    return out.array();
  }

  /** Regenerates the TSV from the independent reader and the documented spec exception. */
  public static void main(String[] args) throws Exception {
    for (var file : files(false)) {
      String name = file.getFileName().toString();
      byte[] ref = expected(file, canonical(ImageIO.read(file.toFile())));
      System.out.println(name + "\t" + hash(ref));
    }
  }
}
