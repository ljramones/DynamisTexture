import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Validates reference decoding before emitting per-image metrics and BC7 mode counts. */
public final class Compare {
  record Run(String encoder, String quality, String threads) {
    String prefix(Corpus image) {
      return image.name() + "-" + encoder + "-" + quality + "-" + threads;
    }
  }

  public static void main(String[] args) throws Exception {
    if (args.length != 5) {
      throw new IllegalArgumentException("Usage: Compare.java manifest corpus results gate|curve csv");
    }
    var corpus = Corpus.verify(Path.of(args[0]), Path.of(args[1]));
    Path results = Path.of(args[2]);
    boolean gate = args[3].equals("gate");
    if (!gate && !args[3].equals("curve")) {
      throw new IllegalArgumentException("gate or curve required");
    }
    List<Run> runs = runs(gate);
    double[] sum = new double[runs.size()];
    try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[4])))) {
      out.println("image,category,encoder,quality,threads,rgb_mse,rgb_psnr_db,alpha_mse,"
          + "alpha_psnr_db,ssim_rgb,source_coverage,decoded_coverage,seconds,"
          + "mode0,mode1,mode2,mode3,mode4,mode5,mode6,mode7");
      for (var entry : corpus) {
        byte[] source = CorpusImage.pixels(entry.path());
        for (int i = 0; i < runs.size(); i++) {
          Run run = runs.get(i);
          String prefix = run.prefix(entry);
          boolean java = run.encoder.equals("java");
          byte[] blocks = java ? Files.readAllBytes(results.resolve(prefix + ".bc7"))
              : CorpusImage.dds(results.resolve(prefix + ".dds"));
          byte[] decoded = CorpusImage.decode(blocks);
          if (java) {
            CorpusImage.verifyAlpha(source, decoded);
          } else {
            CorpusImage.verifyReference(results, prefix, decoded);
          }
          Metrics m = Metrics.measure(source, decoded, 2048, 2048);
          long[] modes = new long[8];
          for (int at = 0; at < blocks.length; at += 16) {
            int mode = Integer.numberOfTrailingZeros(blocks[at] & 255);
            if (mode > 7) {
              throw new IllegalStateException("invalid encoded mode in " + prefix);
            }
            modes[mode]++;
          }
          boolean cutout = entry.category().equals("cutout");
          String secs = gate || run.encoder.equals("ispc") ? "" : seconds(results, prefix, java);
          out.printf(Locale.ROOT, "%s,%s,%s,%s,%s,%.12f,%.12f,%s,%s,%.12f,%s,%s,%s",
              entry.name(), entry.category(), run.encoder, run.quality, run.threads,
              m.rgbMse(), m.rgbPsnr(), entry.alpha() ? Double.toString(m.alphaMse()) : "",
              entry.alpha() ? Double.toString(m.alphaPsnr()) : "", m.ssim(),
              cutout ? Double.toString(m.sourceCoverage()) : "",
              cutout ? Double.toString(m.decodedCoverage()) : "", secs);
          for (long count : modes) {
            out.print("," + count);
          }
          out.println();
          out.flush();
          sum[i] += m.rgbPsnr();
          System.out.printf(Locale.ROOT, "%s RGB %.6f dB%n", prefix, m.rgbPsnr());
        }
      }
      if (out.checkError()) {
        throw new java.io.IOException("writing results failed");
      }
    }
    if (gate) {
      double gap = (sum[0] - sum[1]) / corpus.size();
      System.out.printf(Locale.ROOT, "T-G1 reference %.6f BEST %.6f gap %.6f dB%n",
          sum[0] / corpus.size(), sum[1] / corpus.size(), gap);
      if (gap > 0.5) {
        System.exit(2);
      }
    }
  }

  private static List<Run> runs(boolean gate) {
    if (gate) {
      return List.of(new Run("ispc", "u6", "all"), new Run("java", "BEST", "all"));
    }
    var runs = new ArrayList<Run>();
    for (int u = 0; u <= 6; u++) {
      runs.add(new Run("ispc", "u" + u, "all"));
    }
    for (String threads : List.of("one", "all")) {
      for (int u = 0; u <= 4; u++) {
        runs.add(new Run("cpp", "u" + u, threads));
      }
      for (String quality : List.of("FAST", "BALANCED", "BEST")) {
        runs.add(new Run("java", quality, threads));
      }
    }
    return runs;
  }

  private static String seconds(Path dir, String prefix, boolean java) throws Exception {
    if (java) {
      return Files.readString(dir.resolve(prefix + ".seconds")).trim();
    }
    var match = Pattern.compile("Total encoding time: ([0-9.]+) secs")
        .matcher(Files.readString(dir.resolve(prefix + ".log")));
    if (!match.find()) {
      throw new IllegalStateException("reference did not report encode time: " + prefix);
    }
    return match.group(1);
  }
}
