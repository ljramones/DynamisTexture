import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Native process wall time and the image/level-matched single-thread overhead estimate. */
record NativeTime(double processSeconds, double cpuSeconds, double overheadSeconds, int pairs) {
  private static final Pattern CPU = Pattern.compile("Total encoding time: ([0-9.]+) secs");

  static NativeTime read(Path dir, String prefix, String threads) throws IOException {
    String stem = prefix.substring(0, prefix.length() - threads.length());
    Path repeat = dir.resolve(stem + "timing-pairs.csv");
    if (Files.exists(repeat)) {
      var rows = Files.readAllLines(repeat);
      int count = rows.size() - 1;
      if (count != 6) {
        throw new IOException("incomplete paired native observations: " + repeat);
      }
      double wall = 0, cpu = 0, overhead = 0;
      for (String row : rows.subList(1, rows.size())) {
        String[] values = row.split(",");
        int i = threads.equals("one") ? 0 : 2;
        wall += Double.parseDouble(values[i]);
        cpu += Double.parseDouble(values[i + 1]);
        overhead += Double.parseDouble(values[0]) - Double.parseDouble(values[1]);
      }
      return new NativeTime(wall / count, cpu / count, overhead / count, count);
    }
    return raw(dir, stem, threads);
  }

  static NativeTime raw(Path dir, String stem, String threads) throws IOException {
    String single = stem + "one";
    double oneCpu = cpu(dir, single);
    double oneWall = wall(dir, single);
    if (threads.equals("one")) {
      return new NativeTime(oneWall, oneCpu, oneWall - oneCpu, 1);
    }
    return new NativeTime(wall(dir, stem + threads), cpu(dir, stem + threads), oneWall - oneCpu, 1);
  }

  double encodeSeconds() {
    return processSeconds - overheadSeconds;
  }

  private static double cpu(Path dir, String prefix) throws IOException {
    var match = CPU.matcher(Files.readString(dir.resolve(prefix + ".log")));
    if (!match.find()) {
      throw new IOException("missing upstream encode CPU time for " + prefix);
    }
    return Double.parseDouble(match.group(1));
  }

  private static double wall(Path dir, String prefix) throws IOException {
    return Double.parseDouble(Files.readString(dir.resolve(prefix + ".wall-seconds")).trim());
  }
}
