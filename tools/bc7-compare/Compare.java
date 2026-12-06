import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
    double worst = Double.NEGATIVE_INFINITY;
    try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[4])))) {
      out.println("image,category,encoder,quality,threads,rgb_mse,rgb_psnr_db,alpha_mse,"
          + "alpha_psnr_db,ssim_rgb,source_coverage,decoded_coverage,seconds,"
          + "mode0,mode1,mode2,mode3,mode4,mode5,mode6,mode7,rgba_psnr_db,gate_metric,gate_psnr_db,"
          + "opaque_texels_changed,binary_blocks_changed,max_rgba_error,native_process_wall_s,"
          + "native_encode_cpu_s,matched_single_overhead_s,native_timing_pairs,native_timing_status");
      for (var entry : corpus) {
        byte[] source = CorpusImage.pixels(entry.path());
        double reference = 0;
        double referenceRgb = 0;
        for (int i = 0; i < runs.size(); i++) {
          Run run = runs.get(i);
          String prefix = run.prefix(entry);
          boolean java = run.encoder.equals("java");
          byte[] blocks = java ? Files.readAllBytes(results.resolve(prefix + ".bc7"))
              : CorpusImage.dds(results.resolve(prefix + ".dds"));
          byte[] decoded = CorpusImage.decode(blocks);
          if (java) {
            CorpusImage.verifyAlpha(source, decoded, entry.alpha());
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
          NativeTime timing = !gate && !java ? NativeTime.read(results, prefix, run.threads) : null;
          String secs = "";
          if (!gate) {
            secs = java ? Files.readString(results.resolve(prefix + ".seconds")).trim()
                : Double.toString(timing.encodeSeconds());
          }
          out.printf(Locale.ROOT, "%s,%s,%s,%s,%s,%.12f,%.12f,%s,%s,%.12f,%s,%s,%s",
              entry.name(), entry.category(), run.encoder, run.quality, run.threads,
              m.rgbMse(), m.rgbPsnr(), entry.alpha() ? Double.toString(m.alphaMse()) : "",
              entry.alpha() ? Double.toString(m.alphaPsnr()) : "", m.ssim(),
              cutout ? Double.toString(m.sourceCoverage()) : "",
              cutout ? Double.toString(m.decodedCoverage()) : "", secs);
          for (long count : modes) {
            out.print("," + count);
          }
          double score = entry.alpha() ? m.rgbaPsnr() : m.rgbPsnr();
          out.printf(Locale.ROOT, ",%.12f,%s,%.12f,%d,%d,%d", m.rgbaPsnr(),
              entry.alpha() ? "RGBA" : "RGB", score, m.opaqueChanged(), m.binaryBlocksChanged(),
              m.maxError());
          if (timing == null) {
            out.println(",,,,,");
          } else {
            out.printf(Locale.ROOT, ",%.9f,%.9f,%.9f,%d,%s%n", timing.processSeconds(),
                timing.cpuSeconds(), timing.overheadSeconds(), timing.pairs(),
                timing.encodeSeconds() > 0 ? "positive" : "below_overhead_resolution");
          }
          if (gate && i == 0) {
            reference = score;
            referenceRgb = m.rgbPsnr();
          } else if (gate) {
            worst = Math.max(worst, reference - score);
          }
          out.flush();
          sum[i] += score;
          System.out.printf(Locale.ROOT, "%s gate %s %.6f dB, RGB %.6f dB%n", prefix,
              entry.alpha() ? "RGBA" : "RGB", score, m.rgbPsnr());
          if (gate && java) {
            System.out.printf(Locale.ROOT, "%s gap on %s %.6f dB, gap on RGB %.6f dB%n",
                entry.name(), entry.alpha() ? "RGBA" : "RGB", reference - score,
                referenceRgb - m.rgbPsnr());
          }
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
      System.out.printf(Locale.ROOT, "Worst per-image gap %.6f dB%n", worst);
      if (gap > 0.5 || worst > 1.0) {
        System.exit(2);
      }
      if (gap > 0.2 || worst > 0.5) {
        System.exit(1);
      }
    }
  }

  private static List<Run> runs(boolean gate) {
    if (gate) {
      return List.of(new Run("ispc", "u6", "all"), new Run("java", "BEST", "all"));
    }
    var runs = new ArrayList<Run>();
    for (String threads : List.of("one", "all")) {
      for (int u = 0; u <= 6; u++) {
        runs.add(new Run("ispc", "u" + u, threads));
      }
      for (int u = 0; u <= 4; u++) {
        runs.add(new Run("cpp", "u" + u, threads));
      }
      for (String quality : List.of("FAST", "BALANCED", "BEST")) {
        runs.add(new Run("java", quality, threads));
      }
    }
    return runs;
  }

}
