import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;

/** Checks both NEON targets against their PNGs and the historical x86 quality reference. */
public final class ReferenceWidths {
  public static void main(String[] args) throws Exception {
    if (args.length != 5) {
      throw new IllegalArgumentException("Usage: manifest corpus linux neon4 neon8");
    }
    var corpus = Corpus.verify(Path.of(args[0]), Path.of(args[1]));
    Path[] dirs = {Path.of(args[2]), Path.of(args[3]), Path.of(args[4])};
    double[] totals = new double[3];
    System.out.println("image,linux_db,x4_db,x8_db,x4_seconds,x8_seconds");
    for (var image : corpus) {
      byte[] source = CorpusImage.pixels(image.path());
      String prefix = image.name() + "-ispc-u6-all";
      double[] score = new double[3], seconds = new double[3];
      for (int i = 0; i < dirs.length; i++) {
        byte[] decoded = CorpusImage.decode(CorpusImage.dds(dirs[i].resolve(prefix + ".dds")));
        CorpusImage.verifyReference(dirs[i], prefix, decoded);
        int channels = image.alpha() ? 4 : 3;
        long sse = 0;
        for (int j = 0; j < source.length; j += 4) {
          for (int c = 0; c < channels; c++) {
            int d = (source[j + c] & 255) - (decoded[j + c] & 255);
            sse += d * d;
          }
        }
        score[i] = 10 * StrictMath.log10(65025.0 * channels * (source.length / 4) / sse);
        if (i > 0) {
          var match = Pattern.compile("Total encoding time: ([0-9.]+) secs")
              .matcher(Files.readString(dirs[i].resolve(prefix + ".log")));
          if (!match.find()) {
            throw new IllegalArgumentException("missing native time " + prefix);
          }
          seconds[i] = Double.parseDouble(match.group(1));
          totals[i] += seconds[i];
        }
      }
      System.out.printf(Locale.ROOT, "%s,%.9f,%.9f,%.9f,%.6f,%.6f%n", image.name(),
          score[0], score[1], score[2], seconds[1], seconds[2]);
    }
    System.err.printf(Locale.ROOT, "x4 %.6f s, x8 %.6f s, selected %s%n",
        totals[1], totals[2], totals[1] < totals[2] ? "x4" : "x8");
  }
}
