package org.dynamisengine.texture.mip;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import org.dynamisengine.texture.cook.CookSettings.Usage;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.junit.jupiter.api.Test;

/** The v0.1.0 generator exposes its signed vertical alpha solely for gate classification. */
class MipOracleTest {
  private static final Path FIXTURES = Path.of("src/test/resources/fixtures");
  private static final ValueLayout.OfFloat F32 =
      ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  private record Case(String name, Path file, Usage typical) {}
  private record Policy(MipSettings.Filter filter, MipSettings.EdgeMode edge, Usage usage) {}

  private static final class Stats {
    long samples;
    long changed;
    int maxAlpha;
    long maxCoverage;
    long invisible;
    long cancelled;
    long exemptTexels;
    int exemptMax;
  }

  @Test void quantizedLevelsMatchReleasedGenerator() throws Exception {
    var cases = new ArrayList<>(List.of(
        new Case("albedo", FIXTURES.resolve("bc7/albedo.png"), Usage.COLOR),
        new Case("cutout", FIXTURES.resolve("mip/plant-leaves.png"), Usage.COLOR_CUTOUT),
        new Case("normal", FIXTURES.resolve("bc7/normal.png"), Usage.NORMAL),
        new Case("roughness", FIXTURES.resolve("cook/roughness.png"), Usage.DATA)));
    String corpus = System.getenv("DYNAMIS_TEXTURE_CORPUS");
    if (corpus != null) {
      var manifest = Files.readAllLines(Path.of("tools/corpus/corpus.tsv"));
      assertEquals(13, manifest.size(), "header and twelve pinned inputs");
      for (String line : manifest.subList(1, manifest.size())) {
        String[] fields = line.split("\t");
        Path path = Path.of(corpus, fields[0]);
        assertEquals(fields[3], HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))), fields[0]);
        var usage = switch (fields[1]) {
          case "cutout" -> Usage.COLOR_CUTOUT;
          case "normal" -> Usage.NORMAL;
          case "data" -> Usage.DATA;
          default -> Usage.COLOR;
        };
        cases.add(new Case(fields[0], path, usage));
      }
    }
    var stats = new LinkedHashMap<Policy, Stats>();
    try {
      compareInputs(cases, stats);
    } finally {
      stats.forEach((p, s) -> System.out.printf(Locale.ROOT,
          "MA4 %s %s %s changed=%d/%d (%.8f%%) maxAlpha=%d maxCoverage=%d "
          + "exemptTexels=%d exemptMax=%d invisible=%d cancelled=%d%n", p.filter, p.edge, p.usage, s.changed, s.samples,
          100.0 * s.changed / s.samples, s.maxAlpha, s.maxCoverage, s.exemptTexels, s.exemptMax, s.invisible, s.cancelled));
    }
  }

  private static void compareInputs(List<Case> cases, LinkedHashMap<Policy, Stats> stats)
      throws Exception {
    for (Case item : cases) {
      System.out.println("MA4 input " + item.name);
      var image = ImageDecoders.decode(item.file, DecodeOptions.defaults()).image();
      var usages = new ArrayList<>(List.of(Usage.values()));
      usages.remove(item.typical);
      usages.addFirst(item.typical);
      checkPolicies(item.name, image, usages, stats);
    }
    for (int[] size : List.of(new int[]{13, 7}, new int[]{1, 37}, new int[]{63, 1})) {
      int w = size[0], h = size[1];
      var bytes = new byte[4 * w * h];
      for (int i = 0; i < bytes.length; i++) {
        bytes[i] = (byte) ((i * 37 + (i / 4) * 19) % 256);
      }
      var image = new Image(w, h, PixelFormat.RGBA8_UNORM, ColorSpace.SRGB, w * 4L,
          MemorySegment.ofArray(bytes));
      checkPolicies(w + "x" + h, image, List.of(Usage.values()), stats);
    }
  }

  private static void checkPolicies(String name, Image image, List<Usage> usages,
      LinkedHashMap<Policy, Stats> stats) {
    for (Usage usage : usages) {
      for (var filter : MipSettings.Filter.values()) {
        for (var edge : MipSettings.EdgeMode.values()) {
          var policy = new Policy(filter, edge, usage);
          compare(name, image, policy, stats.computeIfAbsent(policy, p -> new Stats()));
        }
      }
    }
  }

  private static void compare(String name, Image image, Policy p, Stats stats) {
    boolean data = p.usage == Usage.DATA || p.usage == Usage.NORMAL;
    boolean coverage = p.usage == Usage.COLOR_CUTOUT;
    var src = data ? image.withColorSpace(ColorSpace.LINEAR) : image;
    var settings = new MipSettings(p.filter, p.edge, !data,
        coverage ? OptionalDouble.of(0.5) : OptionalDouble.empty(), p.usage == Usage.NORMAL, 1);
    try (var arena = Arena.ofConfined()) {
      var filteredAlpha = new ArrayList<org.dynamisengine.texture.mip.oracle.MipGenerator.Footprint>();
      boolean weighted = !data && src.format().hasAlpha();
      var old = org.dynamisengine.texture.mip.oracle.MipGenerator.generate(src, settings, arena,
          filteredAlpha);
      var current = MipGenerator.generate(src, settings, arena);
      var reference = org.dynamisengine.texture.mip.oracle.Quantize.toRgba8(old, src.colorSpace());
      var candidate = Quantize.toRgba8(current, src.colorSpace());
      assertEquals(reference.levels().size(), candidate.levels().size());
      for (int l = 0; l < reference.levels().size(); l++) {
        var a = reference.levels().get(l);
        var b = candidate.levels().get(l);
        assertEquals(a.width(), b.width());
        assertEquals(a.height(), b.height());
        long oldHits = 0, newHits = 0;
        for (long i = 0; i < a.pixels().byteSize(); i++) {
          int c = (int) (i % 4);
          int v = a.pixels().get(ValueLayout.JAVA_BYTE, i) & 255;
          int w = b.pixels().get(ValueLayout.JAVA_BYTE, i) & 255;
          int delta = Math.abs(v - w);
          stats.samples++;
          if (delta != 0) {
            stats.changed++;
          }
          float oldWorking = old.levels().get(l).pixels().get(F32, i * 4);
          int newWorking = current.levels().get(l).pixels().get(IntegerPixels.Q24, i * 4);
          if (c == 3) {
            stats.maxAlpha = Math.max(stats.maxAlpha, delta);
            if (oldWorking >= 0.5) oldHits++;
            if (newWorking >= IntegerPixels.UNIT / 2) newHits++;
          }
          double alpha = l == 0 ? old.levels().getFirst().pixels().get(F32, (i / 4 * 4 + 3) * 4)
              : filteredAlpha.get(l - 1).alpha()[(int) (i / 4)];
          double kappa = l == 0 ? 0 : filteredAlpha.get(l - 1).kappa()[(int) (i / 4)];
          boolean exempt = l > 0 && weighted && c < 3 && (alpha < 1.0 / 510.0 || kappa > 16);
          if (exempt) {
            if (c == 0) {
              stats.exemptTexels++;
              if (alpha < 1.0 / 510.0) stats.invisible++;
              if (kappa > 16) stats.cancelled++;
            }
            stats.exemptMax = Math.max(stats.exemptMax, delta);
          } else if (delta > 1) {
            fail(String.format(Locale.ROOT,
                "MA4 stop: %s %dx%d %s %s %s %s level=%d (%dx%d) x=%d y=%d channel=%s "
                + "v0.1.0=%d candidate=%d abs=%d oldWorking=%.12g newWorking=%d/16777216 oracleRawAlpha=%.17g kappa=%.17g",
                name, src.width(), src.height(), p.usage, p.filter, p.edge, src.colorSpace(),
                l, a.width(), a.height(), i / 4 % a.width(), i / 4 / a.width(), "RGBA".charAt(c),
                v, w, delta, oldWorking, newWorking, alpha, kappa));
          }
        }
        if (coverage) {
          long difference = Math.abs(oldHits - newHits);
          stats.maxCoverage = Math.max(stats.maxCoverage, difference);
          assertTrue(difference <= 1, name + " " + p + " level " + l + " coverage: "
              + oldHits + " vs " + newHits);
        }
      }
    }
  }
}
