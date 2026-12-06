package org.dynamisengine.texture.ktx2;

import java.nio.file.Files;
import java.nio.file.Path;
import org.dynamisengine.texture.testing.KtxValidator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class Ktx2ValidationTest {
  @BeforeAll static void requirePinnedValidator() throws Exception {
    KtxValidator.requirePinnedValidator();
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
