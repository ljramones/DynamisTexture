package org.dynamisengine.texture.ktx2;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.mip.HdrMipGenerator;
import org.dynamisengine.texture.mip.HdrQuantize;
import org.dynamisengine.texture.mip.MipSettings;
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
    Files.write(raw, new byte[(format.compressed ? 1 : 16) * format.blockBytes()]);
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

  @ParameterizedTest
  @EnumSource(value = VkFormat.class, names = {"R16G16B16A16_SFLOAT", "R32G32B32A32_SFLOAT",
      "B10G11R11_UFLOAT_PACK32", "E5B9G9R9_UFLOAT_PACK32"})
  void corpusCropValidatesWithEveryHdrMip(VkFormat format, @TempDir Path dir) throws Exception {
    Path crop = Path.of("src/test/resources/fixtures/hdr/kloofendal.hdr");
    var image = ImageDecoders.decode(crop, DecodeOptions.defaults()).image();
    try (var arena = Arena.ofConfined()) {
      var chain = HdrMipGenerator.generate(image, MipSettings.defaults(), arena);
      var levels = HdrQuantize.encode(chain, format);
      var path = dir.resolve(format + ".ktx2");
      Ktx2Writer.write(new Ktx2Texture(format.value(), image.width(), image.height(), levels,
          Map.of()), path);
      KtxValidator.validate(path);
      var read = Ktx2Reader.read(path, arena);
      assertEquals(format, read.knownFormat().orElseThrow());
      assertEquals(8, read.levels().size());
      for (int i = 0; i < levels.size(); i++) {
        assertEquals(-1L, read.levels().get(i).mismatch(levels.get(i)));
      }
    }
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
