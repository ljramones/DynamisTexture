import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

/** Packages the Maven build from the repository root. The optional argument is the output directory. */
public final class PackageRelease {
  // Match MeshForge's generated installer, including forwarding every caller-supplied Maven argument.
  private static final String INSTALLER = """
      #!/bin/sh
      set -eu
      cd "$(dirname "$0")"
      install_artifact() {
          base=$1
          extension=$2
          shift 2
          if [ "$extension" = jar ]; then
              set -- "-Dsources=$base-sources.jar" "-Djavadoc=$base-javadoc.jar" "$@"
          fi
          mvn -N -B -ntp org.apache.maven.plugins:maven-install-plugin:3.2.0:install-file \\
              "-Dfile=$base.$extension" "-DpomFile=$base.pom" "$@"
      }
      install_artifact "%s" "jar" "$@"
      """;

  public static void main(String[] args) throws Exception {
    if (args.length > 1) {
      throw new IllegalArgumentException("Usage: java tools/release/PackageRelease.java [output-dir]");
    }
    var factory = DocumentBuilderFactory.newDefaultInstance();
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
    var pom = factory.newDocumentBuilder().parse(Path.of("pom.xml").toFile());
    var xpath = XPathFactory.newDefaultInstance().newXPath();
    String artifact = xpath.evaluate("/project/artifactId", pom);
    String version = xpath.evaluate("/project/version", pom);
    String group = xpath.evaluate("/project/parent/groupId", pom);
    var timestamp = Instant.parse(xpath.evaluate("/project/properties/project.build.outputTimestamp", pom));
    String stem = artifact + "-" + version;
    String base = "repository/" + group.replace('.', '/') + "/" + artifact + "/" + version + "/" + stem;

    var entries = new TreeMap<String, byte[]>();
    entries.put("install.sh", INSTALLER.formatted(base).getBytes(StandardCharsets.UTF_8));
    entries.put(base + ".pom", Files.readAllBytes(Path.of("pom.xml")));
    for (String suffix : new String[]{".jar", "-sources.jar", "-javadoc.jar"}) {
      entries.put(base + suffix, Files.readAllBytes(Path.of("target", stem + suffix)));
    }
    byte[] bundle = archive(stem, entries, LocalDateTime.ofInstant(timestamp, ZoneOffset.UTC));
    String filename = stem + "-maven.zip";
    String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bundle));
    String sums = hash + "  " + filename + "\n";
    Path out = Files.createDirectories(Path.of(args.length == 1 ? args[0] : "target/release"));
    replace(out.resolve(filename), bundle);
    replace(out.resolve("SHA256SUMS"), sums.getBytes(StandardCharsets.US_ASCII));
    System.out.print(sums);
  }

  private static byte[] archive(String stem, SortedMap<String, byte[]> entries, LocalDateTime timestamp)
      throws IOException {
    var output = new ByteArrayOutputStream();
    try (var zip = new ZipOutputStream(output)) {
      zip.setLevel(9);
      for (var file : entries.entrySet()) {
        var entry = new ZipEntry(stem + "/" + file.getKey());
        entry.setTimeLocal(timestamp);
        zip.putNextEntry(entry);
        zip.write(file.getValue());
        zip.closeEntry();
      }
    }
    // ZipOutputStream has no public mode setter. Set the Unix creator and external attributes
    // in our own ZIP32 central directory (PKWARE APPNOTE 4.3.12). File data and CRCs stay intact.
    byte[] bytes = output.toByteArray();
    var zip = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    int end = bytes.length - 22; // This writer emits no archive comment.
    if (zip.getInt(end) != 0x06054b50 || Short.toUnsignedInt(zip.getShort(end + 10)) != entries.size()) {
      throw new IOException("unexpected ZIP end record");
    }
    int pos = zip.getInt(end + 16);
    for (String name : entries.keySet()) {
      if (zip.getInt(pos) != 0x02014b50) {
        throw new IOException("unexpected ZIP directory entry for " + name);
      }
      zip.put(pos + 5, (byte) 3);
      zip.putInt(pos + 38, (name.equals("install.sh") ? 0100755 : 0100644) << 16);
      pos += 46 + Short.toUnsignedInt(zip.getShort(pos + 28))
          + Short.toUnsignedInt(zip.getShort(pos + 30)) + Short.toUnsignedInt(zip.getShort(pos + 32));
    }
    if (pos != end) {
      throw new IOException("unexpected ZIP directory length");
    }
    return bytes;
  }

  private static void replace(Path file, byte[] bytes) throws IOException {
    Path staged = Files.createTempFile(file.getParent(), ".release-", ".tmp");
    try {
      Files.write(staged, bytes);
      Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(staged);
    }
  }
}
