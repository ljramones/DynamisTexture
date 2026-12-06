package org.dynamisengine.texture.cook;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.OptionalDouble;
import org.dynamisengine.texture.bc.BlockDecoder;
import org.dynamisengine.texture.bc.BlockQuality;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.ktx2.Ktx2Reader;
import org.dynamisengine.texture.ktx2.VkFormat;
import org.dynamisengine.texture.mip.MipGenerator;
import org.dynamisengine.texture.mip.MipSettings;
import org.dynamisengine.texture.mip.Quantize;
import org.dynamisengine.texture.testing.KtxValidator;
import org.dynamisengine.texture.testing.PngChunkWriter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CookGoldenTest {
  private static final Path ROOT = Path.of("src/test/resources/fixtures");
  private static final List<String> NAMES = List.of("albedo", "cutout", "normal", "roughness", "odd");
  private static final String[] V1_SHA = {
      "9d524df2d0e25d2965faa633ec5573f3c5251ed41e9b8ce9f9a154c1b03e41cb",
      "c0834d78850ee2663f4758431aba2d39d01ae0be588d5b45df313049fcab0dbb",
      "b6c3361bcb2464e6ae10fa9f7119f7f7495c274198e84b7355275a4cc5b346d3",
      "41364ddda2a0611fdc63acc1ecd4cde1c2ecbe1adf50b71a2cedbbd2fab25dcc",
      "eb5aefb1723056f7a6aa676e3276fe6803bf13895fec78f045758a171fd73047"
  };
  private static final double[][] V1_PSNR = {
      {53.568834, 53.352999, 53.110518, 54.943216, 53.481936, 55.912316, Double.POSITIVE_INFINITY},
      {44.751272, 42.935411, 42.053845, 37.811593, 32.500909, 31.775652, 43.639878, Double.POSITIVE_INFINITY},
      {51.270239, 55.053170, 56.772523, 58.659327, 64.943216, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY},
      {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
          Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY},
      {30.282006, 24.994182, 45.305338, Double.POSITIVE_INFINITY}
  };

  @BeforeAll static void validator() throws Exception {
    KtxValidator.requirePinnedValidator();
  }

  @ParameterizedTest
  @CsvSource({"albedo,COLOR", "cutout,COLOR_CUTOUT", "normal,NORMAL", "roughness,DATA", "odd,COLOR"})
  void cookValidateReadAndCompareEveryLevel(String name, CookSettings.Usage usage,
      @TempDir Path dir) throws Exception {
    Path input = switch (name) {
      case "cutout" -> ROOT.resolve("mip/plant-leaves.png");
      case "roughness" -> ROOT.resolve("cook/roughness.png");
      case "odd" -> gradient(dir);
      default -> ROOT.resolve("bc7/" + name + ".png");
    };
    Path output = dir.resolve("out.ktx2");
    var settings = CookSettings.defaults(usage);
    TextureCooker.cookFile(input, output, settings);
    assertEquals(1, TextureCooker.COOK_VERSION);
    String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(output)));
    KtxValidator.validate(output);
    int golden = NAMES.indexOf(name);
    Image image = ImageDecoders.decode(input, DecodeOptions.defaults()).image();
    boolean data = usage == CookSettings.Usage.DATA || usage == CookSettings.Usage.NORMAL;
    if (data) {
      image = image.withColorSpace(ColorSpace.LINEAR);
    }
    var policy = new MipSettings(MipSettings.Filter.BOX, MipSettings.EdgeMode.CLAMP, !data,
        usage == CookSettings.Usage.COLOR_CUTOUT ? OptionalDouble.of(0.5) : OptionalDouble.empty(),
        usage == CookSettings.Usage.NORMAL, 1);
    try (var arena = Arena.ofConfined()) {
      var texture = Ktx2Reader.read(output, arena);
      assertEquals(data ? VkFormat.BC7_UNORM_BLOCK : VkFormat.BC7_SRGB_BLOCK,
          texture.knownFormat().orElseThrow());
      assertArrayEquals("DynamisTexture cook 1\0".getBytes(StandardCharsets.UTF_8),
          texture.keyValues().get("KTXwriter"));
      var reference = Quantize.toRgba8(MipGenerator.generate(image, policy, arena), image.colorSpace());
      assertEquals(reference.levels().size(), texture.levels().size());
      int channels = image.format().hasAlpha() ? 4 : 3;
      double[] scores = new double[texture.levels().size()];
      for (int level = 0; level < scores.length; level++) {
        var ref = reference.levels().get(level);
        int w = Math.max(1, image.width() >> level), h = Math.max(1, image.height() >> level);
        var bytes = texture.levels().get(level);
        assertEquals(16L * Math.ceilDiv(w, 4) * Math.ceilDiv(h, 4), bytes.byteSize());
        var decoded = BlockDecoder.decode(texture.knownFormat().orElseThrow(), bytes, w, h);
        long squared = 0;
        for (long pixel = 0; pixel < ref.pixels().byteSize(); pixel += 4) {
          for (int c = 0; c < channels; c++) {
            long at = pixel + c;
            int d = (ref.pixels().get(ValueLayout.JAVA_BYTE, at) & 255)
                - (decoded.pixels().get(ValueLayout.JAVA_BYTE, at) & 255);
            squared += d * d;
          }
          if (channels == 3) {
            assertTrue((decoded.pixels().get(ValueLayout.JAVA_BYTE, pixel + 3) & 255) >= 254);
          }
        }
        scores[level] = 10 * StrictMath.log10(65025.0 * channels * w * h / squared);
      }
      System.out.println("GOLDEN " + name + " " + sha + " " + Arrays.toString(scores));
      assertEquals(V1_SHA[golden], sha);
      assertEquals(V1_PSNR[golden].length, scores.length);
      for (int i = 0; i < scores.length; i++) {
        assertTrue(scores[i] >= V1_PSNR[golden][i] - 0.01, name + " level " + i);
      }
    }
  }

  @Test void settingsIdentityCoversEveryRecordComponentAndWorkersPreserveBytes(@TempDir Path dir)
      throws Exception {
    var base = CookSettings.defaults();
    var record = CookSettings.class.getRecordComponents();
    var ctor = CookSettings.class.getDeclaredConstructor(
        Arrays.stream(record).map(c -> c.getType()).toArray(Class<?>[]::new));
    Path input = gradient(dir);
    Path baseline = dir.resolve("baseline.ktx2");
    TextureCooker.cookFile(input, baseline, base);
    for (int i = 0; i < record.length; i++) {
      Object[] args = new Object[record.length];
      for (int j = 0; j < args.length; j++) {
        args[j] = record[j].getAccessor().invoke(base);
      }
      args[i] = switch (record[i].getName()) {
        case "usage" -> CookSettings.Usage.NORMAL;
        case "format" -> CookSettings.Format.RGBA8;
        case "bc7Quality" -> BlockQuality.FAST;
        case "filter" -> MipSettings.Filter.KAISER;
        case "edgeMode" -> MipSettings.EdgeMode.MIRROR;
        case "alphaThreshold" -> 0.75;
        case "mipmaps" -> false;
        case "parallelism" -> base.parallelism() == 1 ? 8 : 1;
        default -> throw new AssertionError("missing identity test: " + record[i]);
      };
      var changed = ctor.newInstance(args);
      if (record[i].getName().equals("parallelism")) {
        assertEquals(base.identity(), changed.identity());
        Path parallel = dir.resolve("parallel.ktx2");
        TextureCooker.cookFile(input, parallel, changed);
        assertEquals(-1, Files.mismatch(baseline, parallel));
      } else {
        assertNotEquals(base.identity(), changed.identity());
      }
    }
  }

  @Test void rgba8BaseOnlyPreservesRawDataSamples(@TempDir Path dir) throws Exception {
    var decoded = ImageDecoders.decode(gradient(dir), DecodeOptions.defaults());
    var settings = new CookSettings(CookSettings.Usage.DATA, CookSettings.Format.RGBA8,
        BlockQuality.FAST, MipSettings.Filter.BOX, MipSettings.EdgeMode.CLAMP, 0.5, false, 1);
    var result = TextureCooker.cook(decoded, settings);
    assertEquals(VkFormat.R8G8B8A8_UNORM, result.knownFormat().orElseThrow());
    assertEquals(1, result.levels().size());
    assertEquals(-1, decoded.image().pixels().mismatch(result.levels().getFirst()));
  }

  static Path gradient(Path dir) throws Exception {
    byte[] rows = new byte[7 * (1 + 13 * 4)];
    for (int y = 0; y < 7; y++) {
      for (int x = 0; x < 13; x++) {
        int at = y * 53 + 1 + 4 * x;
        rows[at] = (byte) (x * 21);
        rows[at + 1] = (byte) (y * 42);
        rows[at + 2] = (byte) (13 * x + 9 * y);
        rows[at + 3] = (byte) (7 * x + 24 * y);
      }
    }
    var chunks = List.of(new PngChunkWriter.Chunk("IHDR", PngChunkWriter.header(13, 7, 8, 6, 0)),
        new PngChunkWriter.Chunk("IDAT", PngChunkWriter.zip(rows)),
        new PngChunkWriter.Chunk("IEND", new byte[0]));
    Path path = dir.resolve("gradient.png");
    return Files.write(path, PngChunkWriter.write(chunks));
  }
}
