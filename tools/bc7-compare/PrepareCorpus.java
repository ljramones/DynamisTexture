import java.awt.image.Raster;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;

/** Offline deterministic conversion of the original Poly Haven raw samples to the T2 PNGs. */
public final class PrepareCorpus {
  static final int SIZE = 2048;

  public static void main(String[] args) throws Exception {
    if (args.length != 3) {
      throw new IllegalArgumentException("Usage: PrepareCorpus.java corpus.tsv sources output");
    }
    Path destination = Files.createDirectories(Path.of(args[2]));
    for (String line : Files.readAllLines(Path.of(args[0])).subList(1, 13)) {
      String[] f = line.split("\t");
      Raster color = source(Path.of(args[1]), f[4], f[5]);
      Raster alpha = f[6].equals("-") ? null : source(Path.of(args[1]), f[6], f[7]);
      int channels = alpha == null ? 3 : 4;
      byte[] raw = new byte[(channels * SIZE + 1) * SIZE];
      int offset = 0;
      int intermediate = 0;
      for (int y = 0; y < SIZE; y++) {
        offset++; // PNG filter None
        for (int x = 0; x < SIZE; x++) {
          for (int c = 0; c < 3; c++) {
            raw[offset++] = (byte) sample(color, x, y, color.getNumBands() == 1 ? 0 : c);
          }
          if (alpha != null) {
            int a = sample(alpha, x, y, 0);
            if (f[1].equals("cutout")) {
              a = a >= 128 ? 255 : 0;
            }
            intermediate += a > 0 && a < 255 ? 1 : 0;
            raw[offset++] = (byte) a;
          }
        }
      }
      if (f[1].equals("smooth-alpha") && intermediate == 0) {
        throw new IllegalStateException("source has no intermediate alpha values: " + f[0]);
      }
      byte[] png = png(raw, channels);
      String digest = hash(png);
      if (!digest.equals(f[3])) {
        throw new IllegalStateException("prepared SHA-256 mismatch: " + f[0]);
      }
      Files.write(destination.resolve(f[0]), png);
      System.out.println(f[0] + " " + digest + " intermediate_alpha_texels=" + intermediate);
    }
  }

  private static Raster source(Path dir, String url, String digest) throws Exception {
    Path file = dir.resolve(Path.of(URI.create(url).getPath()).getFileName());
    if (!hash(Files.readAllBytes(file)).equals(digest)) {
      throw new IllegalArgumentException("original SHA-256 mismatch: " + file);
    }
    var raster = ImageIO.read(file.toFile()).getRaster();
    if (raster.getWidth() != SIZE || raster.getHeight() != SIZE) {
      throw new IllegalArgumentException("expected a 2K square: " + file);
    }
    return raster;
  }

  private static int sample(Raster r, int x, int y, int c) {
    int max = (1 << r.getSampleModel().getSampleSize(c)) - 1;
    return (r.getSample(x, y, c) * 255 + max / 2) / max;
  }

  private static String hash(byte[] data) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
  }

  private static byte[] png(byte[] raw, int channels) throws Exception {
    var buffer = new ByteArrayOutputStream();
    var out = new DataOutputStream(buffer);
    out.writeLong(0x89504e470d0a1a0aL);
    var header = new ByteArrayOutputStream();
    var h = new DataOutputStream(header);
    h.writeInt(SIZE);
    h.writeInt(SIZE);
    h.write(new byte[]{8, (byte) (channels == 4 ? 6 : 2), 0, 0, 0});
    chunk(out, "IHDR", header.toByteArray());
    // Stored DEFLATE blocks give identical file hashes with every JDK and zlib version.
    var compressed = new ByteArrayOutputStream();
    var z = new DataOutputStream(compressed);
    z.writeShort(0x7801);
    for (int i = 0; i < raw.length; i += 65535) {
      int n = Math.min(raw.length - i, 65535);
      z.writeByte(i + n == raw.length ? 1 : 0);
      z.writeShort(Short.reverseBytes((short) n));
      z.writeShort(Short.reverseBytes((short) ~n));
      z.write(raw, i, n);
    }
    var adler = new Adler32();
    adler.update(raw);
    z.writeInt((int) adler.getValue());
    chunk(out, "IDAT", compressed.toByteArray());
    chunk(out, "IEND", new byte[0]);
    return buffer.toByteArray();
  }

  private static void chunk(DataOutputStream out, String type, byte[] data) throws Exception {
    byte[] name = type.getBytes(StandardCharsets.US_ASCII);
    var crc = new CRC32();
    crc.update(name);
    crc.update(data);
    out.writeInt(data.length);
    out.write(name);
    out.write(data);
    out.writeInt((int) crc.getValue());
  }
}
