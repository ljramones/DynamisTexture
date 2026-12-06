package org.dynamisengine.texture.ktx2;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.dynamisengine.texture.testing.KtxValidator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

class Ktx2ValidationTest {
  @BeforeAll static void requirePinnedValidator() throws Exception {
    KtxValidator.requirePinnedValidator();
  }

  @ParameterizedTest
  @EnumSource(VkFormat.class)
  void descriptorMatchesKhronosCreate(VkFormat format, @TempDir Path dir) throws Exception {
    Path raw = dir.resolve("block.raw");
    Path reference = dir.resolve("reference.ktx2");
    Files.write(raw, new byte[format.compressed ? format.blockBytes() : 64]);
    var process = new ProcessBuilder("ktx", "create", "--raw", "--format", format.name(),
        "--width", "4", "--height", "4", raw.toString(), reference.toString()).redirectErrorStream(true).start();
    String log = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertEquals(0, process.waitFor(), log);
    byte[] file = Files.readAllBytes(reference);
    var header = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
    int offset = header.getInt(48);
    assertEquals(format.value(), header.getInt(12));
    assertArrayEquals(Arrays.copyOfRange(file, offset, offset + header.getInt(52)), KtxLayout.descriptor(format));
    assertEquals(format, Ktx2Reader.read(header, reference.toString()).knownFormat().orElseThrow());
  }

  @ParameterizedTest(name = "{0} {1}x{2} full={3}")
  @MethodSource("org.dynamisengine.texture.ktx2.KtxFixtures#cases")
  void validatesWithoutWarnings(VkFormat format, int w, int h, boolean full) throws Exception {
    Path root = Files.createDirectories(Path.of("target/ktx2"));
    Path output = root.resolve(format + "-" + w + "x" + h + (full ? "-full" : "-single") + ".ktx2");
    Ktx2Writer.write(KtxFixtures.texture(format, w, h, full), output);
    KtxValidator.validate(output);
  }
}
