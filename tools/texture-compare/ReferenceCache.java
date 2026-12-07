import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Immutable content-addressed outputs of the pinned Linux x86-64 BC6H reference. */
final class ReferenceCache {
  static final String BINARY = "424573b545093ea882416fa674cf0810cf8efe1a369c70ce773191198c3deacd";
  final Path input;
  final String operation;
  final String inputHash;
  final Path entry;

  ReferenceCache(Path input, String operation) throws Exception {
    this.input = input;
    this.operation = operation;
    if (!operation.matches("decode-113|encode-(95|96)-q[0-9.a-fxp+-]+")) {
      throw new IllegalArgumentException("unknown operation " + operation);
    }
    inputHash = hash(input);
    Path root = Path.of(System.getProperty("dynamis.texture.referenceCache",
        Path.of(System.getProperty("user.home"), ".cache", "dynamis-texture", "reference").toString()));
    entry = root.resolve("compressonator-4.6.0-linux-amd64").resolve(BINARY).resolve(inputHash).resolve(operation);
  }

  static String encode(boolean signed, String quality) {
    float q = Float.parseFloat(quality);
    if (!(q >= 0 && q <= 1)) throw new IllegalArgumentException("quality outside [0,1]");
    return "encode-" + (signed ? 96 : 95) + "-q" + Float.toHexString(q == 0 ? 0 : q);
  }

  static String hash(Path path) throws Exception {
    var md = MessageDigest.getInstance("SHA-256");
    try (var in = new DigestInputStream(Files.newInputStream(path), md)) {
      in.transferTo(java.io.OutputStream.nullOutputStream());
    }
    return HexFormat.of().formatHex(md.digest());
  }

  private void validate(Path output) throws Exception {
    var source = header(input);
    var result = header(output);
    int w = source.getInt(16), h = source.getInt(12);
    if (w <= 0 || h <= 0 || result.getInt(16) != w || result.getInt(12) != h) {
      throw new IOException("reference extent mismatch " + output);
    }
    boolean decode = operation.equals("decode-113");
    int dxgi = decode ? source.getInt(128) : Integer.parseInt(operation.substring(7, 9));
    if (decode ? source.getInt(84) != 0x30315844 || dxgi != 95 && dxgi != 96
            : source.getInt(84) != 0x30315844 || source.getInt(128) != 10) {
      throw new IOException("unexpected input format " + input);
    }
    long blockBytes = Math.multiplyExact(16L * Math.ceilDiv(w, 4), Math.ceilDiv(h, 4));
    long halfBytes = Math.multiplyExact(8L * w, h);
    if (Files.size(input) != 148 + (decode ? blockBytes : halfBytes)
        || Files.size(output) != (decode ? 128 + halfBytes : 148 + blockBytes)
        || (decode ? result.getInt(84) != 113
            : result.getInt(84) != 0x30315844 || result.getInt(128) != dxgi)) {
      throw new IOException("incomplete or unexpected reference DDS " + output);
    }
  }

  private static ByteBuffer header(Path path) throws Exception {
    try (InputStream in = Files.newInputStream(path)) {
      var bytes = ByteBuffer.wrap(in.readNBytes(148)).order(ByteOrder.LITTLE_ENDIAN);
      if (bytes.limit() < 128 || bytes.getInt(0) != 0x20534444 || bytes.getInt(4) != 124) {
        throw new IOException("invalid DDS " + path);
      }
      return bytes;
    }
  }

  boolean restore(Path destination) throws Exception {
    if (!Files.exists(entry)) return false;
    Path data = entry.resolve("output.dds");
    String expected = Files.readString(entry.resolve("SHA256")).strip();
    if (!hash(data).equals(expected)) throw new IOException("reference cache digest mismatch " + entry);
    validate(data);
    if (!Files.isRegularFile(destination) || !hash(destination).equals(expected)) {
      copyAtomic(data, destination);
    }
    return true;
  }

  // Adoption is explicit. A named file in a previous work directory alone is never a cache hit.
  void publish(Path output) throws Exception {
    if (!hash(input).equals(inputHash)) throw new IOException("input changed during reference operation: " + input);
    validate(output);
    String digest = hash(output);
    if (Files.exists(entry)) {
      if (!Files.readString(entry.resolve("SHA256")).strip().equals(digest)
          || !hash(entry.resolve("output.dds")).equals(digest)) throw new IOException("conflicting cache entry " + entry);
      return;
    }
    Files.createDirectories(entry.getParent());
    Path pending = Files.createTempDirectory(entry.getParent(), ".pending-");
    try {
      Files.copy(output, pending.resolve("output.dds"));
      Files.writeString(pending.resolve("SHA256"), digest + "\n");
      try {
        Files.move(pending, entry, StandardCopyOption.ATOMIC_MOVE);
      } catch (IOException failure) {
        if (!Files.isDirectory(entry) || !hash(entry.resolve("output.dds")).equals(digest)
            || !Files.readString(entry.resolve("SHA256")).strip().equals(digest)) throw failure;
      }
    } finally {
      Files.deleteIfExists(pending.resolve("output.dds"));
      Files.deleteIfExists(pending.resolve("SHA256"));
      Files.deleteIfExists(pending);
    }
  }

  static void copyAtomic(Path source, Path destination) throws IOException {
    Path parent = Files.createDirectories(destination.toAbsolutePath().getParent());
    Path stage = Files.createTempFile(parent, ".reference-", ".tmp");
    try {
      Files.copy(source, stage, StandardCopyOption.REPLACE_EXISTING);
      Files.move(stage, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(stage);
    }
  }

  public static void main(String[] args) throws Exception {
    if (args.length < 4) throw new IllegalArgumentException("adopt|restore INPUT OUTPUT decode|uf|sf [QUALITY]");
    String op = switch (args[3]) {
      case "decode" -> "decode-113";
      case "uf", "sf" -> encode(args[3].equals("sf"), args[4]);
      default -> throw new IllegalArgumentException("unknown format " + args[3]);
    };
    var cache = new ReferenceCache(Path.of(args[1]), op);
    Path output = Path.of(args[2]);
    switch (args[0]) {
      case "adopt" -> cache.publish(output);
      case "restore" -> {
        if (!cache.restore(output)) throw new IOException("cache miss " + cache.entry);
      }
      default -> throw new IllegalArgumentException("unknown action " + args[0]);
    }
  }
}
