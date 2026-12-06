import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Samples host activity inside the benchmark lock, before the encoder starts. */
final class TimingLoad {
  private record Usage(long group, double seconds) {}

  static void awaitIdle(Path directory, String step) throws Exception {
    var bean = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
    Path log = directory.resolve("timing-load.csv");
    if (!Files.exists(log)) {
      Files.writeString(log, "utc,step,load_average_1m,busy_cores,decision,max_outside_group_cores\n");
    }
    while (true) {
      bean.getCpuLoad();
      var before = processes();
      long start = System.nanoTime();
      Thread.sleep(3000);
      var after = processes();
      double elapsed = (System.nanoTime() - start) / 1.0e9;
      double load = bean.getCpuLoad();
      if (load < 0 || bean.getSystemLoadAverage() < 0) {
        throw new IllegalStateException("system CPU load unavailable for " + step);
      }
      double busy = load * bean.getAvailableProcessors();
      var groups = new HashMap<Long, Double>();
      for (var entry : after.entrySet()) {
        Usage previous = before.get(entry.getKey());
        Usage now = entry.getValue();
        double delta = previous == null ? now.seconds() : now.seconds() - previous.seconds();
        groups.merge(now.group(), Math.max(0, delta) / elapsed, Double::sum);
      }
      double peak = groups.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
      boolean ready = peak <= 1.25;
      Files.writeString(log, String.format(Locale.ROOT, "%s,%s,%.3f,%.3f,%s,%.3f%n", Instant.now(),
          step, bean.getSystemLoadAverage(), busy, ready ? "run" : "wait", peak),
          StandardOpenOption.APPEND);
      if (ready) {
        return;
      }
      Thread.sleep(12000);
    }
  }

  // Sample cumulative process CPU time. Include cooperating workers in the same process group.
  // macOS exposes other PIDs through ProcessHandle but omits their totalCpuDuration.
  private static Map<Long, Usage> processes() throws Exception {
    var ps = new ProcessBuilder("/bin/ps", "-Ao", "pid=,pgid=,time=").start();
    long self = ProcessHandle.current().pid();
    var result = new HashMap<Long, Usage>();
    try (var reader = ps.inputReader()) {
      for (String line; (line = reader.readLine()) != null;) {
        String[] fields = line.strip().split("\\s+");
        long pid = Long.parseLong(fields[0]);
        if (pid == self || pid == ps.pid()) {
          continue;
        }
        double seconds = 0;
        for (String part : fields[2].split(":")) {
          seconds = 60 * seconds + Double.parseDouble(part);
        }
        result.put(pid, new Usage(Long.parseLong(fields[1]), seconds));
      }
    }
    if (ps.waitFor() != 0 || result.isEmpty()) {
      throw new IllegalStateException("could not sample outside process CPU time");
    }
    return result;
  }
}
