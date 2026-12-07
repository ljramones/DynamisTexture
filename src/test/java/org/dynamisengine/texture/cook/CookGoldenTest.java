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
  private static final List<String> NAMES = List.of("albedo", "cutout", "normal", "roughness", "odd", "leaf-bc1", "gradient-bc3");
  private static final String[] V3_SHA = {
      "64936a70b3ff2178dcdfb3cd362e594d873bde4847ed49ceb6b77a73608141ca",
      "846c5957dab8ba5d05cadfd95d2e23c54fb2c64837cfeedcf57b432872a5b0c0",
      "4ea333661097a8d53f21388bb02eee706d280ab2a3eaada67bc949d2536b24dc",
      "5fa2d259d12ae0abc400f10c2576b84488368a6992e79dbf0bf70497b9e9bb31",
      "a244ee0cfcd83257ded5bdabdc769d7d75770cdafeca68a19437eef36df3670f",
      "6c4d704d5717678ad3e76efc656c5eec784b8c1f987487a0665a9b4c5fded361",
      "878c613749c2fffb056e42a631d479e4da86fa4614f3924cf73f1bd4daf69445"
  };
  private static final double[][] V3_PSNR = {
      {53.568834, 53.352999, 53.110518, 54.943216, 53.481936, 55.912316, Double.POSITIVE_INFINITY},
      {44.751272, 42.935411, 42.055154, 37.811593, 32.498589, 31.912876, 43.639878, Double.POSITIVE_INFINITY},
      {55.684137, 61.899119, 63.762223, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY},
      {72.376894, 69.548678, 69.770180, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY},
      {30.282006, 24.994182, 45.305338, Double.POSITIVE_INFINITY},
      {35.715835, 36.416810, 36.833185, 36.890288, 41.414962, 44.885693, 49.891716, Double.POSITIVE_INFINITY},
      {25.435418, 19.699688, 30.319236, Double.POSITIVE_INFINITY}
  };
  // Mean, 99th percentile and maximum angular error in degrees, at each normal mip.
  private static final double[][] NORMAL_ANGLES = {
      {0.166561, 0.900290, 2.237707},
      {0.206026, 0.674018, 0.809377},
      {0.185018, 0.549286, 0.678998},
      {0.171098, 0.285280, 0.285280},
      {0.208235, 0.278018, 0.278018},
      {0.256064, 0.304140, 0.304140},
      {0.224881, 0.224881, 0.224881}
  };

  @BeforeAll static void validator() throws Exception {
    KtxValidator.requirePinnedValidator();
  }

  @ParameterizedTest
  @CsvSource({"albedo,COLOR", "cutout,COLOR_CUTOUT", "normal,NORMAL", "roughness,DATA", "odd,COLOR",
      "leaf-bc1,COLOR_CUTOUT", "gradient-bc3,COLOR"})
  void cookValidateReadAndCompareEveryLevel(String name, CookSettings.Usage usage,
      @TempDir Path dir) throws Exception {
    Path input = switch (name) {
      case "cutout", "leaf-bc1" -> ROOT.resolve("mip/plant-leaves.png");
      case "roughness" -> ROOT.resolve("cook/roughness.png");
      case "odd", "gradient-bc3" -> gradient(dir);
      default -> ROOT.resolve("bc7/" + name + ".png");
    };
    Path output = dir.resolve("out.ktx2");
    var defaults = CookSettings.defaults(usage);
    var format = switch (name) {
      case "leaf-bc1" -> CookSettings.Format.BC1;
      case "gradient-bc3" -> CookSettings.Format.BC3;
      default -> CookSettings.Format.AUTO;
    };
    var settings = new CookSettings(usage, format, defaults.quality(), defaults.filter(),
        defaults.edgeMode(), defaults.alphaThreshold(), true, defaults.parallelism());
    TextureCooker.cookFile(input, output, settings);
    assertEquals(3, TextureCooker.COOK_VERSION);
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
      var vk = switch (name) {
        case "normal" -> VkFormat.BC5_UNORM_BLOCK;
        case "roughness" -> VkFormat.BC4_UNORM_BLOCK;
        case "leaf-bc1" -> VkFormat.BC1_RGBA_SRGB_BLOCK;
        case "gradient-bc3" -> VkFormat.BC3_SRGB_BLOCK;
        default -> VkFormat.BC7_SRGB_BLOCK;
      };
      assertEquals(vk, texture.knownFormat().orElseThrow());
      assertArrayEquals("DynamisTexture cook 3\0".getBytes(StandardCharsets.UTF_8),
          texture.keyValues().get("KTXwriter"));
      var working = MipGenerator.generate(image, policy, arena);
      var reference = name.equals("leaf-bc1") ? Quantize.toCutoutRgba8(working, image.colorSpace(), 1 << 23)
          : Quantize.toRgba8(working, image.colorSpace());
      assertEquals(reference.levels().size(), texture.levels().size());
      int channels = image.format().hasAlpha() && vk != VkFormat.BC1_RGBA_SRGB_BLOCK ? 4 : 3;
      double[] scores = new double[texture.levels().size()];
      for (int level = 0; level < scores.length; level++) {
        var ref = reference.levels().get(level);
        int w = Math.max(1, image.width() >> level), h = Math.max(1, image.height() >> level);
        var bytes = texture.levels().get(level);
        assertEquals((long) vk.blockBytes() * Math.ceilDiv(w, 4) * Math.ceilDiv(h, 4), bytes.byteSize());
        var decoded = BlockDecoder.decode(texture.knownFormat().orElseThrow(), bytes, w, h);
        if (data) {
          scores[level] = CookMetrics.scalar(ref, decoded, bytes);
          if (usage == CookSettings.Usage.NORMAL) {
            var angles = CookMetrics.angles(working.levels().get(level), decoded);
            for (int metric = 0; metric < angles.length; metric++) {
              assertTrue(angles[metric] <= NORMAL_ANGLES[level][metric] + 0.001,
                  "normal angle at mip " + level + ": " + Arrays.toString(angles));
            }
          }
          continue;
        }
        long squared = 0, samples = 0;
        for (long pixel = 0; pixel < ref.pixels().byteSize(); pixel += 4) {
          if (vk == VkFormat.BC1_RGBA_SRGB_BLOCK) {
            int alpha = ref.pixels().get(ValueLayout.JAVA_BYTE, pixel + 3) & 255;
            assertEquals(alpha, decoded.pixels().get(ValueLayout.JAVA_BYTE, pixel + 3) & 255);
            if (alpha == 0) continue;
          }
          samples += channels;
          for (int c = 0; c < channels; c++) {
            long at = pixel + c;
            int d = (ref.pixels().get(ValueLayout.JAVA_BYTE, at) & 255)
                - (decoded.pixels().get(ValueLayout.JAVA_BYTE, at) & 255);
            squared += d * d;
          }
          if (channels == 3 && vk == VkFormat.BC7_SRGB_BLOCK) {
            assertTrue((decoded.pixels().get(ValueLayout.JAVA_BYTE, pixel + 3) & 255) >= 254);
          }
        }
        scores[level] = squared == 0 ? Double.POSITIVE_INFINITY : 10 * StrictMath.log10(65025.0 * samples / squared);
      }
      System.out.println("GOLDEN " + name + " " + sha + " " + Arrays.toString(scores));
      assertEquals(V3_SHA[golden], sha);
      assertEquals(V3_PSNR[golden].length, scores.length);
      for (int i = 0; i < scores.length; i++) {
        assertTrue(scores[i] >= V3_PSNR[golden][i] - 0.01, name + " level " + i);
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
        case "quality" -> BlockQuality.FAST;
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
