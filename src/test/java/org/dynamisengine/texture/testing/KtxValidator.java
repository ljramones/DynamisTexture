package org.dynamisengine.texture.testing;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/** Shared version and JSON verdict checks for all external Khronos validation. */
public final class KtxValidator {
  private KtxValidator() {}

  public static void requirePinnedValidator() throws Exception {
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

  public static void validate(Path output) throws Exception {
    var validator = new ProcessBuilder("ktx", "validate", "--warnings-as-errors", "--format",
        "json", output.toString()).redirectErrorStream(true).start();
    String report = new String(validator.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertEquals(0, validator.waitFor(), report);
    assertTrue(report.contains("\"valid\": true"), report);
  }
}
