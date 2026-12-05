package org.dynamisengine.texture.ktx2;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class Ktx2ValidationTest {
  @BeforeAll static void requirePinnedValidator() throws Exception {
    Process version;
    try {
      version = new ProcessBuilder("ktx", "--version").redirectErrorStream(true).start();
    } catch (IOException missing) {
      if (Boolean.parseBoolean(System.getenv("DYNAMIS_TEXTURE_REQUIRE_KTX"))) { throw missing; }
      assumeTrue(false, "KTX-Software 4.4.2 is unavailable: " + missing.getMessage());
      return;
    }
    String output = new String(version.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertEquals(0, version.waitFor(), output);
    assertTrue(output.trim().endsWith("v4.4.2"), output);
  }

  @ParameterizedTest(name = "{0} {1}x{2} full={3}")
  @MethodSource("org.dynamisengine.texture.ktx2.KtxFixtures#cases")
  void validatesWithoutWarnings(VkFormat format, int w, int h, boolean full) throws Exception {
    Path root = Files.createDirectories(Path.of("target/ktx2"));
    Path output = root.resolve(format + "-" + w + "x" + h + (full ? "-full" : "-single") + ".ktx2");
    Ktx2Writer.write(KtxFixtures.texture(format, w, h, full), output);
    var validator = new ProcessBuilder("ktx", "validate", "--warnings-as-errors", "--format",
        "json", output.toString()).redirectErrorStream(true).start();
    String report = new String(validator.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertEquals(0, validator.waitFor(), report);
    assertTrue(report.contains("\"valid\": true"), report);
  }
}
