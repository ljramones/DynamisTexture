import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Adds five paired observations wherever the first native wall estimate was nonpositive. */
public final class RepeatTimings {
  public static void main(String[] args) throws Exception {
    if (args.length != 4) {
      throw new IllegalArgumentException("usage: manifest corpus results bc7enc");
    }
    var corpus = Corpus.verify(Path.of(args[0]), Path.of(args[1]));
    Path results = Path.of(args[2]).toAbsolutePath(), binary = Path.of(args[3]).toAbsolutePath();
    for (Corpus image : corpus) {
      for (String encoder : List.of("ispc", "cpp")) {
        for (int u = 0; u <= (encoder.equals("ispc") ? 6 : 4); u++) {
          String stem = image.name() + "-" + encoder + "-u" + u + "-";
          Path pairs = results.resolve(stem + "timing-pairs.csv");
          if (Files.exists(pairs) || NativeTime.raw(results, stem, "all").encodeSeconds() > 0) {
            continue;
          }
          var rows = new ArrayList<String>();
          rows.add("one_wall_s,one_cpu_s,all_wall_s,all_cpu_s");
          rows.add(observation(results, stem));
          for (int i = 1; i <= 5; i++) {
            Path trial = Files.createDirectories(results.resolve("timing-repeats").resolve("pair-" + i));
            var order = i % 2 == 1 ? List.of("all", "one") : List.of("one", "all");
            for (String threads : order) {
              NativeRuns.encode(image, encoder, u, threads, binary, trial);
              String prefix = stem + threads;
              Path dds = trial.resolve(prefix + ".dds");
              CorpusImage.verifyReference(trial, prefix, CorpusImage.decode(CorpusImage.dds(dds)));
              if (Files.mismatch(dds, results.resolve(prefix + ".dds")) != -1) {
                throw new IllegalStateException("reference changed output in " + prefix);
              }
            }
            rows.add(observation(trial, stem));
          }
          Path tmp = Files.createTempFile(results, stem, ".tmp");
          Files.write(tmp, rows);
          Files.move(tmp, pairs, StandardCopyOption.ATOMIC_MOVE);
          System.out.println(stem + "all mean paired wall estimate: "
              + NativeTime.read(results, stem + "all", "all").encodeSeconds());
        }
      }
    }
  }

  private static String observation(Path directory, String stem) throws Exception {
    var one = NativeTime.raw(directory, stem, "one");
    var all = NativeTime.raw(directory, stem, "all");
    return one.processSeconds() + "," + one.cpuSeconds() + ","
        + all.processSeconds() + "," + all.cpuSeconds();
  }
}
