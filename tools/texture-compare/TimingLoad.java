import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Samples host activity inside the benchmark lock, before the encoder starts. */
final class TimingLoad {
  private record Usage(long group, double seconds) {}

  static void awaitIdle(Path directory, String step) throws Exception {
    long seconds = Long.parseLong(System.getProperty("dynamis.texture.idleTimeoutSeconds", "60"));
    if (seconds <= 0) {
      throw new IllegalArgumentException("dynamis.texture.idleTimeoutSeconds must be positive");
    }
    long deadline = System.nanoTime() + Duration.ofSeconds(seconds).toNanos();
    Path log = directory.resolve("timing-load.csv");
    if (!Files.exists(log)) {
      Files.writeString(log, "utc,step,load_average_1m,busy_cores,decision,max_outside_group_cores\n");
    }
    while (deadline - System.nanoTime() > 0) {
      var sample = new FutureTask<>(TimingLoad::sample);
      Thread.startVirtualThread(sample);
      try {
        Reading reading = sample.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        boolean ready = reading.peak() <= 1.25;
        Files.writeString(log, String.format(Locale.ROOT, "%s,%s,%.3f,%.3f,%s,%.3f%n",
            Instant.now(), step, reading.average(), reading.busy(), ready ? "run" : "wait",
            reading.peak()), StandardOpenOption.APPEND);
        if (ready) {
          return;
        }
      } catch (TimeoutException expired) {
        break;
      } finally {
        sample.cancel(true);
      }
      TimeUnit.NANOSECONDS.sleep(Math.min(TimeUnit.SECONDS.toNanos(12), deadline - System.nanoTime()));
    }
    Files.writeString(log, Instant.now() + "," + step + ",,,timeout,\n", StandardOpenOption.APPEND);
    throw new TimeoutException("Host did not qualify as idle within " + seconds
        + " s for " + step + ". Retry this timing under the benchmark lock.");
  }

  private record Reading(double average, double busy, double peak) {}

  private static Reading sample() throws Exception {
    var bean = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
    bean.getCpuLoad();
    var before = processes();
    long start = System.nanoTime();
    Thread.sleep(3000);
    var after = processes();
    double elapsed = (System.nanoTime() - start) / 1.0e9;
    double load = bean.getCpuLoad();
    double average = bean.getSystemLoadAverage();
    if (load < 0 || average < 0) {
      throw new IllegalStateException("system CPU load unavailable");
    }
    var groups = new HashMap<Long, Double>();
    for (var entry : after.entrySet()) {
      Usage previous = before.get(entry.getKey());
      Usage now = entry.getValue();
      double delta = previous == null ? now.seconds() : now.seconds() - previous.seconds();
      groups.merge(now.group(), Math.max(0, delta) / elapsed, Double::sum);
    }
    double peak = groups.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
    return new Reading(average, load * bean.getAvailableProcessors(), peak);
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
