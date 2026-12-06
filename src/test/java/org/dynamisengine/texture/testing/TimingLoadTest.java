package org.dynamisengine.texture.testing;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TimingLoadTest {
  @Test void timedDriverExitsBeforeEncodingWhenIdleBudgetExpires(@TempDir Path dir)
      throws Exception {
    // The normal source launcher verifies twelve 2K images before the first load sample.
    Path png = dir.resolve("input.png");
    ImageIO.write(new BufferedImage(2048, 2048, BufferedImage.TYPE_INT_RGB), "png", png.toFile());
    byte[] pixels = Files.readAllBytes(png);
    String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pixels));
    StringBuilder rows = new StringBuilder("file\tcategory\tlicense\tsha\tsource\thash\talpha\thash\n");
    for (int i = 0; i < 12; i++) {
      String file = "texture-" + i + ".png";
      Files.write(dir.resolve(file), pixels);
      rows.append(file).append("\tdata\tCC0-1.0\t").append(digest).append("\tx\tx\tx\tx\n");
    }
    Path manifest = dir.resolve("corpus.tsv");
    Files.writeString(manifest, rows);
    Path output = dir.resolve("driver.log");
    var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
        "-Ddynamis.texture.idleTimeoutSeconds=1", "tools/texture-compare/NativeRuns.java",
        manifest.toString(), dir.toString(), dir.toString(), dir.resolve("unused-encoder").toString(),
        "ispc", "highest", "one").redirectErrorStream(true).redirectOutput(output.toFile()).start();
    try {
      assertTrue(process.waitFor(30, TimeUnit.SECONDS), "driver held the idle wait past its budget");
      assertNotEquals(0, process.exitValue());
      assertTrue(Files.readString(output).contains("TimeoutException"), Files.readString(output));
      // A full CPU sample requires three seconds. A one-second budget must always expire.
      var log = Files.readAllLines(dir.resolve("timing-load.csv"));
      assertEquals(2, log.size());
      assertTrue(log.get(1).endsWith(",texture-0-ispc-u6-one,,,timeout,"), log.toString());
      assertFalse(Files.exists(dir.resolve("texture-0-ispc-u6-one.wall-seconds")));
    } finally {
      process.destroyForcibly();
    }
  }
}
