import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Locale;

/** Samples host activity inside the benchmark lock, before the encoder starts. */
final class TimingLoad {
  static void awaitIdle(Path directory, String step) throws Exception {
    var bean = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
    Path log = directory.resolve("timing-load.csv");
    if (!Files.exists(log)) {
      Files.writeString(log, "utc,step,load_average_1m,busy_cores,decision\n");
    }
    while (true) {
      bean.getCpuLoad();
      Thread.sleep(3000);
      double load = bean.getCpuLoad();
      if (load < 0 || bean.getSystemLoadAverage() < 0) {
        throw new IllegalStateException("system CPU load unavailable for " + step);
      }
      double busy = load * bean.getAvailableProcessors();
      boolean ready = busy <= 1.25;
      Files.writeString(log, String.format(Locale.ROOT, "%s,%s,%.3f,%.3f,%s%n", Instant.now(),
          step, bean.getSystemLoadAverage(), busy, ready ? "run" : "wait"), StandardOpenOption.APPEND);
      if (ready) {
        return;
      }
      Thread.sleep(12000);
    }
  }
}
