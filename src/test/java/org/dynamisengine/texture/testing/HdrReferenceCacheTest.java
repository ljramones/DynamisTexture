package org.dynamisengine.texture.testing;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HdrReferenceCacheTest {
  @Test void keysIncludeBytesFormatQualityAndCheckTheOutputDigest(@TempDir Path work) throws Exception {
    Path classes = Files.createDirectory(work.resolve("classes"));
    assertEquals(0, new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/javac").toString(),
        "-d", classes.toString(), "-sourcepath", "tools/texture-compare", "tools/texture-compare/HdrReferences.java").inheritIO().start().waitFor());
    Path source = work.resolve("source.dds"), original = work.resolve("blocks.dds"), restored = work.resolve("restored.dds");
    Files.write(source, dds(10, 128));
    byte[] expected = dds(95, 16);
    Files.write(original, expected);
    assertEquals(0, run(work, classes, "adopt", source, original, "uf", "1"));
    assertEquals(0, run(work, classes, "restore", source, restored, "uf", "1.00"));
    assertArrayEquals(expected, Files.readAllBytes(restored));
    Path decoded = work.resolve("decoded.dds");
    byte[] half = new byte[128 + 4 * 4 * 8];
    ByteBuffer.wrap(half).order(ByteOrder.LITTLE_ENDIAN).putInt(0, 0x20534444)
        .putInt(4, 124).putInt(12, 4).putInt(16, 4).putInt(84, 113);
    Files.write(decoded, half);
    assertEquals(0, run(work, classes, "adopt", restored, decoded, "decode", ""));
    Path inputs = Files.createDirectory(work.resolve("inputs"));
    Files.copy(source, inputs.resolve("cached-uf.dds"));
    // A warm cache must satisfy the ordinary corpus driver with the container offline.
    assertEquals(0, new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
        "-Ddynamis.texture.referenceCache=" + work.resolve("cache"), "-cp", classes.toString(),
        "HdrReferences", work.toString(), "nonexistent-reference-container", "1").inheritIO().start().waitFor());
    assertArrayEquals(half, Files.readAllBytes(work.resolve("amd/cached-uf-q1-decoded.dds")));
    assertNotEquals(0, run(work, classes, "restore", source, restored, "sf", "1"));
    assertNotEquals(0, run(work, classes, "restore", source, restored, "uf", ".25"));
    byte[] other = dds(10, 128);
    other[148]++;
    Path different = work.resolve("different.dds");
    Files.write(different, other);
    assertNotEquals(0, run(work, classes, "restore", different, restored, "uf", "1"));
    try (var files = Files.walk(work.resolve("cache"))) {
      var cached = files.filter(f -> f.getFileName().toString().equals("output.dds")
          && f.getParent().getFileName().toString().startsWith("encode-")).findFirst().orElseThrow();
      expected[148]++;
      Files.write(cached, expected);
    }
    assertNotEquals(0, run(work, classes, "restore", source, restored, "uf", "1"));
    assertTrue(Files.readString(work.resolve("driver.log")).contains("digest mismatch"));
  }

  private static byte[] dds(int format, int payload) {
    var bytes = ByteBuffer.allocate(148 + payload).order(ByteOrder.LITTLE_ENDIAN);
    bytes.putInt(0, 0x20534444).putInt(4, 124).putInt(12, 4).putInt(16, 4);
    bytes.putInt(84, 0x30315844).putInt(128, format);
    return bytes.array();
  }

  private static int run(Path work, Path classes, String action, Path input, Path output, String sign,
      String quality) throws Exception {
    return new ProcessBuilder(List.of(Path.of(System.getProperty("java.home"), "bin/java").toString(),
        "-Ddynamis.texture.referenceCache=" + work.resolve("cache"), "-cp", classes.toString(), "ReferenceCache",
        action, input.toString(), output.toString(), sign, quality)).redirectErrorStream(true)
        .redirectOutput(work.resolve("driver.log").toFile()).start().waitFor();
  }
}
