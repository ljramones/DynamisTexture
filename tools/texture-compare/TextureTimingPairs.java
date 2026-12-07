import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Resolves nonpositive overhead-adjusted all-core wall times with matched one/all repeats. */
public final class TextureTimingPairs {
  private record Pair(double oneWall, double oneCpu, double allWall, double allCpu) {
    NativeTime all(int pairs) { return new NativeTime(allWall, allCpu, oneWall - oneCpu, pairs); }
    String row() { return oneWall + "," + oneCpu + "," + allWall + "," + allCpu; }
  }

  public static void main(String[] args) throws Exception {
    if (args.length != 2 || System.getenv("DYNAMISGPU_BENCHMARK_LOCK_FD") == null) {
      throw new IllegalArgumentException("run under the benchmark lock: WORK BC7ENC");
    }
    Path root = Path.of(args[0]).toAbsolutePath(), dir = root.resolve("ref");
    List<Path> paths;
    try (var stream = Files.list(dir)) {
      paths = stream.filter(p -> p.getFileName().toString().endsWith("-all.wall-seconds")).sorted().toList();
    }
    for (var path : paths) {
      String name = path.getFileName().toString();
      String prefix = name.substring(0, name.length() - "all.wall-seconds".length());
      Path recorded = dir.resolve(prefix + "pairs.csv");
      if (!needsRepeats(dir, prefix)) continue;
      int split = prefix.indexOf('-'), tool = prefix.indexOf("-rgbcx-");
      String format = prefix.substring(0, split), image = prefix.substring(split + 1, tool);
      String level = prefix.substring(tool + "-rgbcx-".length(), prefix.length() - 1);
      System.setProperty("dynamis.texture.image", image);
      var rows = new ArrayList<String>();
      rows.add("one_wall_s,one_cpu_s,all_wall_s,all_cpu_s");
      rows.add(observe(dir, prefix).row());
      for (int i = 1; i <= 6; i++) {
        Path trial = Files.createDirectories(root.resolve("timing-repeats/pair-" + i));
        if (!Files.exists(trial.resolve("inputs"))) Files.createSymbolicLink(trial.resolve("inputs"), root.resolve("inputs"));
        var order = i % 2 == 1 ? List.of("all", "one") : List.of("one", "all");
        for (String threads : order) {
          TextureReferences.main(new String[]{trial.toString(), format, "rgbcx", level, threads, args[1]});
          String file = prefix + threads + ".dds";
          if (Files.mismatch(dir.resolve(file), trial.resolve("ref").resolve(file)) != -1) {
            throw new IOException("reference changed output in " + file);
          }
        }
        rows.add(observe(trial.resolve("ref"), prefix).row());
      }
      Path tmp = Files.createTempFile(dir, prefix, ".tmp");
      Files.write(tmp, rows);
      Files.move(tmp, recorded, StandardCopyOption.ATOMIC_MOVE);
    }
  }

  private static Pair observe(Path dir, String stem) throws IOException {
    var one = NativeTime.raw(dir, stem, "one");
    var all = NativeTime.raw(dir, stem, "all");
    return new Pair(one.processSeconds(), one.cpuSeconds(), all.processSeconds(), all.cpuSeconds());
  }

  static boolean needsRepeats(Path dir, String prefix) throws IOException {
    return !Files.isRegularFile(dir.resolve(prefix + "pairs.csv"))
        && NativeTime.raw(dir, prefix, "all").encodeSeconds() <= 0;
  }

  static NativeTime all(Path dir, String prefix) throws IOException {
    Path path = dir.resolve(prefix + "pairs.csv");
    var initial = NativeTime.raw(dir, prefix, "all");
    if (!Files.exists(path)) {
      if (initial.encodeSeconds() <= 0) throw new IOException("run TextureTimingPairs for " + prefix);
      return initial;
    }
    var pairs = new ArrayList<NativeTime>();
    for (String row : Files.readAllLines(path).stream().skip(1).toList()) {
      String[] f = row.split(",");
      pairs.add(new Pair(Double.parseDouble(f[0]), Double.parseDouble(f[1]),
          Double.parseDouble(f[2]), Double.parseDouble(f[3])).all(7));
    }
    if (pairs.size() != 7) throw new IOException("incomplete timing pairs: " + path);
    pairs.sort(Comparator.comparingDouble(NativeTime::encodeSeconds));
    return pairs.get(3);
  }
}
