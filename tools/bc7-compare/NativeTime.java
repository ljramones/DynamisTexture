import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Native process wall time and the image/level-matched single-thread overhead estimate. */
record NativeTime(double processSeconds, double cpuSeconds, double overheadSeconds) {
  private static final Pattern CPU = Pattern.compile("Total encoding time: ([0-9.]+) secs");

  static NativeTime read(Path dir, String prefix, String threads) throws IOException {
    String single = prefix.substring(0, prefix.length() - threads.length()) + "one";
    double oneCpu = cpu(dir, single);
    double oneWall = wall(dir, single);
    if (threads.equals("one")) {
      return new NativeTime(oneWall, oneCpu, oneWall - oneCpu);
    }
    return new NativeTime(wall(dir, prefix), cpu(dir, prefix), oneWall - oneCpu);
  }

  double encodeSeconds() {
    double seconds = processSeconds - overheadSeconds;
    if (!(seconds > 0)) {
      throw new IllegalStateException("nonpositive encode wall estimate: " + this);
    }
    return seconds;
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
