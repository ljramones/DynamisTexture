import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;

/** Verified offline source list, shared by the native and Java comparison paths. */
record Corpus(String name, String category, Path path, boolean alpha) {
  static List<Corpus> verify(Path manifest, Path dir) throws Exception {
    return verify(manifest, dir, false);
  }

  static List<Corpus> verify(Path manifest, Path dir, boolean hdr) throws Exception {
    dir = Path.of(System.getProperty("dynamis.texture.corpus", dir.toString()));
    var result = new ArrayList<Corpus>();
    var names = new HashSet<String>();
    for (String row : Files.readAllLines(manifest).stream().skip(1).toList()) {
      String[] f = row.split("\t");
      boolean isHdr = f.length > 1 && f[1].equals("hdr");
      if (f.length != 8 || !f[0].matches(isHdr ? "[a-z0-9_-]+\\.hdr" : "[a-z0-9-]+\\.png") || !names.add(f[0])
          || !f[2].equals("CC0-1.0")) {
        throw new IllegalArgumentException("invalid corpus row " + row);
      }
      if (hdr != isHdr) continue;
      Path file = dir.resolve(f[0]);
      byte[] data = Files.readAllBytes(file);
      var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
      if (!hash.equals(f[3])) {
        throw new IllegalArgumentException("SHA-256 mismatch: " + file);
      }
      if (isHdr) {
        result.add(new Corpus(f[0].substring(0, f[0].length() - 4), f[1], file.toAbsolutePath(), false));
        continue;
      }
      var header = ByteBuffer.wrap(data);
      if (data.length < 33 || header.getLong(0) != 0x89504e470d0a1a0aL
          || header.getInt(8) != 13 || header.getInt(12) != 0x49484452
          || header.getInt(16) != 2048 || header.getInt(20) != 2048
          || data[24] != 8 || (data[25] != 2 && data[25] != 6)) {
        throw new IllegalArgumentException("expected 2048x2048 8-bit RGB/RGBA PNG: " + file);
      }
      result.add(new Corpus(f[0].replace(".png", ""), f[1], file.toAbsolutePath(), data[25] == 6));
    }
    if (result.size() != (hdr ? 6 : 12)) {
      throw new IllegalArgumentException(hdr ? "expected 6 HDR images" : "expected 12 LDR images");
    }
    return result;
  }
}
