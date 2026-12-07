package org.dynamisengine.texture.mip;

import static org.junit.jupiter.api.Assertions.*;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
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
import java.util.zip.GZIPOutputStream;
import org.dynamisengine.texture.cook.CookSettings.Usage;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.junit.jupiter.api.Test;

/** Compares full mip chains and classifies differences using the released oracle's footprint. */
class MipOracleTest {
  private static final Path FIXTURES = Path.of("src/test/resources/fixtures");
  private static final ValueLayout.OfFloat F32 =
      ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  private record Case(String name, Path file, Usage typical) {}
  private record Policy(MipSettings.Filter filter, MipSettings.EdgeMode edge, Usage usage) {}

  private static final int LOW_ALPHA = 1, CANCELLED_ALPHA = 2, SHORT_NORMAL = 4,
      CANCELLED_NORMAL = 8, COVERAGE = 16;
  private static final String[] REASONS = {"lowAlpha", "cancelledAlpha", "shortNormal", "cancelledNormal", "coverageAlpha"};

  private static final class Stats {
    long samples;
    long changed;
    int maxAlpha;
    long maxCoverage;
    long steps;
    long stepOutsideOne;
    long stepDefects;
    int maxBoundedDelta;
    long coverageChecks;
    long coverageDefects;
    long chainCoverageMisses;
    long outsideOne;
    long rgbUnion;
    final long[] counts = new long[REASONS.length];
    final int[] maxima = new int[REASONS.length];

    void observe(int mask, int delta) {
      for (int i = 0; i < counts.length; i++) {
        if ((mask & (1 << i)) != 0) {
          counts[i]++;
          maxima[i] = Math.max(maxima[i], delta);
        }
      }
    }

    String exceptions() {
      var out = new StringBuilder();
      for (int i = 0; i < counts.length; i++) {
        out.append(' ').append(REASONS[i]).append('=').append(counts[i]).append('/').append(maxima[i]);
      }
      return out.toString();
    }
  }

  @Test void quantizedLevelsMatchReleasedGenerator() throws Exception {
    var cases = new ArrayList<>(List.of(
        new Case("albedo", FIXTURES.resolve("bc7/albedo.png"), Usage.COLOR),
        new Case("cutout", FIXTURES.resolve("mip/plant-leaves.png"), Usage.COLOR_CUTOUT),
        new Case("normal", FIXTURES.resolve("bc7/normal.png"), Usage.NORMAL),
        new Case("roughness", FIXTURES.resolve("cook/roughness.png"), Usage.DATA)));
    String corpus = System.getenv("DYNAMIS_TEXTURE_CORPUS");
    if (corpus != null) {
      var manifest = Files.readAllLines(Path.of("tools/corpus/corpus.tsv")).stream()
          .filter(row -> !row.split("\\t")[1].equals("hdr")).toList();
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
    Path diagnostics = Path.of(System.getenv().getOrDefault("DYNAMIS_TEXTURE_MA4_DIAGNOSTICS",
        "target/ma4-outliers.csv.gz"));
    Files.createDirectories(diagnostics.toAbsolutePath().getParent());
    try (var out = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(
        Files.newOutputStream(diagnostics), 65536), StandardCharsets.UTF_8), 65536)) {
      out.write("comparison,image,filter,edge,usage,level,x,y,channel,oracle,candidate,delta,oracle_working,candidate_q24,raw_alpha,kappa_alpha,length,kappa_n,exception_mask\n");
      compareInputs(cases, stats, out);
    }
    stats.forEach((p, v) -> System.out.printf(Locale.ROOT,
        "MA4 %s %s %s changed=%d/%d maxAlpha=%d maxCoverage=%d rgbUnion=%d outsideOne=%d%s "
            + "steps=%d stepOutsideOne=%d maxBounded=%d stepDefects=%d coverageChecks=%d coverageDefects=%d chainCoverageMisses=%d%n",
        p.filter, p.edge, p.usage, v.changed, v.samples, v.maxAlpha, v.maxCoverage, v.rgbUnion,
        v.outsideOne, v.exceptions(), v.steps, v.stepOutsideOne, v.maxBoundedDelta, v.stepDefects,
        v.coverageChecks, v.coverageDefects, v.chainCoverageMisses));
    assertEquals(0, stats.values().stream().mapToLong(v -> v.stepDefects + v.coverageDefects).sum(),
        "Full matrix complete. See " + diagnostics.toAbsolutePath());
  }

  private static void compareInputs(List<Case> cases, LinkedHashMap<Policy, Stats> stats, BufferedWriter out)
      throws Exception {
    for (Case item : cases) {
      System.out.println("MA4 input " + item.name);
      var image = ImageDecoders.decode(item.file, DecodeOptions.defaults()).image();
      var usages = new ArrayList<>(List.of(Usage.values()));
      usages.remove(item.typical);
      usages.addFirst(item.typical);
      checkPolicies(item.name, image, usages, stats, out);
    }
    for (int[] size : List.of(new int[]{13, 7}, new int[]{1, 37}, new int[]{63, 1})) {
      int w = size[0], h = size[1];
      var bytes = new byte[4 * w * h];
      for (int i = 0; i < bytes.length; i++) {
        bytes[i] = (byte) ((i * 37 + (i / 4) * 19) % 256);
      }
      var image = new Image(w, h, PixelFormat.RGBA8_UNORM, ColorSpace.SRGB, w * 4L,
          MemorySegment.ofArray(bytes));
      checkPolicies(w + "x" + h, image, List.of(Usage.values()), stats, out);
    }
  }

  private static void checkPolicies(String name, Image image, List<Usage> usages,
      LinkedHashMap<Policy, Stats> stats, BufferedWriter out) throws IOException {
    for (Usage usage : usages) {
      for (var filter : MipSettings.Filter.values()) {
        for (var edge : MipSettings.EdgeMode.values()) {
          var policy = new Policy(filter, edge, usage);
          compare(name, image, policy, stats.computeIfAbsent(policy, p -> new Stats()), out);
        }
      }
    }
  }

  private static void compare(String name, Image image, Policy p, Stats stats, BufferedWriter out) throws IOException {
    boolean data = p.usage == Usage.DATA || p.usage == Usage.NORMAL;
    boolean coverage = p.usage == Usage.COLOR_CUTOUT;
    var src = data ? image.withColorSpace(ColorSpace.LINEAR) : image;
    var settings = new MipSettings(p.filter, p.edge, !data,
        coverage ? OptionalDouble.of(0.5) : OptionalDouble.empty(), p.usage == Usage.NORMAL, 1);
    try (var arena = Arena.ofConfined()) {
      var filteredAlpha = new ArrayList<org.dynamisengine.texture.mip.oracle.MipGenerator.Footprint>();
      boolean weighted = !data && src.format().hasAlpha();
      var rawLevels = new ArrayList<Image>();
      var old = org.dynamisengine.texture.mip.oracle.MipGenerator.generate(src, settings, arena,
          filteredAlpha, rawLevels);
      var plan = MipGenerator.plan(src.width(), src.height(), src.format(), src.colorSpace(), settings);
      long baseSize = (long) src.width() * src.height();
      long baseHits = coverage ? oracleHits(rawLevels.getFirst()) : 0;
      var current = MipGenerator.generate(src, settings, arena);
      var reference = org.dynamisengine.texture.mip.oracle.Quantize.toRgba8(old, src.colorSpace());
      var candidate = Quantize.toRgba8(current, src.colorSpace());
      assertEquals(reference.levels().size(), candidate.levels().size());
      for (int l = 0; l < reference.levels().size(); l++) {
        try (var scratch = Arena.ofConfined()) {
          var step = l == 0 ? current.levels().getFirst()
              : replayLevel(rawLevels.get(l - 1), plan, l, weighted, baseHits, baseSize, scratch);
          var stepCodes = l == 0 ? candidate.levels().getFirst()
              : Quantize.toRgba8(new MipChain(List.of(step), scratch), src.colorSpace()).levels().getFirst();
          compareLevel(name, p, stats, out, l, old.levels().get(l), current.levels().get(l),
              reference.levels().get(l), candidate.levels().get(l), step, stepCodes,
              l == 0 ? null : filteredAlpha.get(l - 1), weighted, coverage, baseHits, baseSize);
        }
      }
    }
  }

  private static Image replayLevel(Image rawOracle, MipPlan plan, int level, boolean weighted,
      long baseHits, long baseSize, Arena scratch) {
    var input = scratch.allocate(rawOracle.pixels().byteSize(), 4);
    for (long at = 0; at < input.byteSize(); at += 4) {
      double value = rawOracle.pixels().get(F32, at);
      input.set(IntegerPixels.Q24, at, Math.toIntExact(Math.round(value * IntegerPixels.UNIT)));
    }
    var dest = plan.levels().get(level);
    long stride = 16L * dest.width();
    var pixels = scratch.allocate(stride * dest.height(), 4);
    MipGenerator.downsample(input, plan.levels().get(level - 1), dest, pixels, weighted,
        plan.settings().normalMap(), null);
    if (plan.threshold() >= 0) IntegerCoverage.preserve(pixels, plan.threshold(), baseHits, baseSize);
    return new Image(dest.width(), dest.height(), PixelFormat.RGBA32_Q24, ColorSpace.LINEAR, stride, pixels);
  }

  private static long oracleHits(Image level) {
    long hits = 0;
    for (long at = 12; at < level.pixels().byteSize(); at += 16) {
      if (level.pixels().get(F32, at) >= 0.5f) hits++;
    }
    return hits;
  }

  private static boolean meetsTarget(long count, long reference, long size, long baseHits, long baseSize) {
    long numerator = Math.multiplyExact(baseHits, size);
    long error = Math.abs(Math.multiplyExact(count, baseSize) - numerator);
    long referenceError = Math.abs(Math.multiplyExact(reference, baseSize) - numerator);
    return error <= baseSize || error <= referenceError;
  }

  @Test void coverageAcceptanceUsesTheExactFractionalTarget() {
    // The leaves Box target is 171698 + 1/16. Exercise both choices from CR27.
    assertTrue(meetsTarget(171699, 171697, 262144, 2747169, 4194304));
    // For an exact target of ten hits, a one-texel miss is allowed even if M1 hits it.
    assertTrue(meetsTarget(9, 10, 20, 1, 2));
    assertTrue(meetsTarget(8, 12, 20, 1, 2));
    assertTrue(meetsTarget(8, 7, 20, 1, 2));
    assertFalse(meetsTarget(8, 9, 20, 1, 2));
  }

  private static void compareLevel(String name, Policy p, Stats stats, BufferedWriter out, int l,
      Image oldWorking, Image chainWorking, Image referenceCodes, Image chainCodes, Image step, Image stepCodes,
      org.dynamisengine.texture.mip.oracle.MipGenerator.Footprint observed, boolean weighted,
      boolean coverage, long baseHits, long baseSize) throws IOException {
    stats.steps++;
    int width = referenceCodes.width();
    int height = referenceCodes.height();
    assertEquals(width, chainCodes.width());
    assertEquals(height, chainCodes.height());
    assertEquals(width, stepCodes.width());
    assertEquals(height, stepCodes.height());
    long oldHits = 0, newHits = 0, stepHits = 0;
    for (int pixel = 0; pixel < (long) width * height; pixel++) {
      long base = 4L * pixel;
      double alpha = observed == null ? oldWorking.pixels().get(F32, (base + 3) * 4)
          : observed.alpha()[pixel];
      double ka = observed == null ? 0 : observed.kappa()[pixel];
      boolean normal = observed != null && p.usage == Usage.NORMAL;
      double length = normal ? observed.length()[pixel] : 0;
      double kn = normal ? observed.normalKappa()[pixel] : 0;
      int rgbMask = 0;
      if (weighted && l > 0) {
        if (alpha < 1.0 / 510) rgbMask |= LOW_ALPHA;
        if (ka > 16) rgbMask |= CANCELLED_ALPHA;
      }
      if (normal) {
        if (length < 1.0 / 510) rgbMask |= SHORT_NORMAL;
        if (kn > 16) rgbMask |= CANCELLED_NORMAL;
      }
      if (rgbMask != 0) stats.rgbUnion++;
      int alphaMask = coverage && l > 0 ? COVERAGE : 0;
      int maxRgb = 0;
      for (int c = 0; c < 4; c++) {
        long i = base + c;
        int v = referenceCodes.pixels().get(ValueLayout.JAVA_BYTE, i) & 255;
        int w = chainCodes.pixels().get(ValueLayout.JAVA_BYTE, i) & 255;
        int delta = Math.abs(v - w);
        int stepCode = stepCodes.pixels().get(ValueLayout.JAVA_BYTE, i) & 255;
        int stepDelta = Math.abs(v - stepCode);
        int mask = c == 3 ? alphaMask : rgbMask;
        if (mask == 0) stats.maxBoundedDelta = Math.max(stats.maxBoundedDelta, stepDelta);
        if (stepDelta > 1) {
          stats.stepOutsideOne++;
          if (mask == 0) stats.stepDefects++;
          writeDifference(out, "step", name, p, l, width, pixel, c, v, stepCode,
              oldWorking, step, alpha, ka, length, kn, mask);
        }
        stats.samples++;
        if (delta != 0) stats.changed++;
        if (c == 3) {
          stats.maxAlpha = Math.max(stats.maxAlpha, delta);
          if (alphaMask != 0) stats.observe(alphaMask, delta);
          if (coverage) {
            if (oldWorking.pixels().get(F32, i * 4) >= 0.5) oldHits++;
            if (step.pixels().get(IntegerPixels.Q24, i * 4) >= IntegerPixels.UNIT / 2) stepHits++;
            if (chainWorking.pixels().get(IntegerPixels.Q24, i * 4) >= IntegerPixels.UNIT / 2) newHits++;
          }
        } else {
          maxRgb = Math.max(maxRgb, delta);
        }
        if (delta > 1) {
          stats.outsideOne++;
          writeDifference(out, "chain", name, p, l, width, pixel, c, v, w,
              oldWorking, chainWorking, alpha, ka, length, kn, mask);
        }
      }
      if (rgbMask != 0) stats.observe(rgbMask, maxRgb);
      if (name.equals("grass.png") && normal && p.filter == MipSettings.Filter.KAISER
          && p.edge == MipSettings.EdgeMode.CLAMP && l == 1 && pixel == 15 * width + 351) {
        System.out.printf(Locale.ROOT, "PIN grass (351,15) length=%.15g kappa_n=%.15g%n", length, kn);
      }
    }
    if (coverage) {
      long difference = Math.abs(oldHits - newHits);
      stats.maxCoverage = Math.max(stats.maxCoverage, difference);
      long size = (long) width * height;
      stats.coverageChecks++;
      if (!meetsTarget(newHits, oldHits, size, baseHits, baseSize)) stats.chainCoverageMisses++;
      if (!meetsTarget(stepHits, oldHits, size, baseHits, baseSize)) {
        stats.coverageDefects++;
        out.write("step," + name + "," + p.filter + "," + p.edge + "," + p.usage + "," + l
            + ",,,coverage," + oldHits + "," + stepHits + "," + Math.abs(oldHits - stepHits)
            + ",,,,,,,0\n");
      }
    }
  }

  private static void writeDifference(BufferedWriter out, String comparison, String name, Policy p,
      int level, int width, int pixel, int channel, int v, int w, Image oracle, Image result,
      double alpha, double ka, double length, double kn, int mask) throws IOException {
    long at = ((long) pixel * 4 + channel) * 4;
    out.write(comparison + "," + name + "," + p.filter + "," + p.edge + "," + p.usage + "," + level
        + "," + pixel % width + "," + pixel / width + "," + "RGBA".charAt(channel) + "," + v
        + "," + w + "," + Math.abs(v - w) + "," + oracle.pixels().get(F32, at) + ","
        + result.pixels().get(IntegerPixels.Q24, at) + "," + alpha + "," + ka + "," + length
        + "," + kn + "," + mask + "\n");
  }
}
