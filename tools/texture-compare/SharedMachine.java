import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Foreground controller for independent heavy operations on the shared benchmark host. */
final class SharedMachine {
  private static final String WRAPPER = "/Users/larrymitchell/Dynamis/Layer2-Geometry-Animation/DynamisGPU/scripts/with-benchmark-lock.py";
  private static final Pattern LOAD = Pattern.compile("load averages?:\\s*([0-9]+(?:\\.[0-9]+)?)");
  private static final Path LOCK = Path.of("/tmp/dynamis-gpu-benchmark.lock");

  static void acquired(Path marker, String step) throws IOException {
    String fd = System.getenv("DYNAMISGPU_BENCHMARK_LOCK_FD");
    if (fd == null) throw new IllegalStateException("shared lock required");
    String identity = "\t" + ProcessHandle.current().pid() + "\t" + fd + "\t" + step + "\n";
    Path log = marker.toAbsolutePath().getParent().resolve("lock-steps.tsv");
    Files.writeString(log, Instant.now() + "\tacquired" + identity,
        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
    Files.writeString(marker, Instant.now().toString());
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      try {
        Files.writeString(log, Instant.now() + "\tworker-exit" + identity,
            java.nio.file.StandardOpenOption.APPEND);
      } catch (IOException failure) {
        System.err.println("Could not record worker exit: " + failure);
      }
    }));
  }

  static boolean lowLoad(Path log) throws Exception {
    var process = new ProcessBuilder("uptime").redirectErrorStream(true).start();
    String line = new String(process.getInputStream().readAllBytes()).strip();
    var match = LOAD.matcher(line);
    if (process.waitFor() != 0 || !match.find()) throw new IOException("cannot read load: " + line);
    Files.writeString(log, Instant.now() + " " + line + "\n", java.nio.file.StandardOpenOption.CREATE,
        java.nio.file.StandardOpenOption.APPEND);
    return Double.parseDouble(match.group(1)) <= 4;
  }

  static void foreground(Path work, boolean timed, List<String> command) throws Exception {
    if (System.getenv("DYNAMISGPU_BENCHMARK_LOCK_FD") != null) {
      throw new IllegalStateException("start this controller outside the lock; it acquires the lock per step");
    }
    Path marker = Files.createTempFile(work, ".lock-acquired-", ".txt");
    Files.delete(marker);
    Instant nextReport = Instant.now().plus(Duration.ofMinutes(30));
    try {
      while (true) {
        if (timed && !lowLoad(work.resolve("uptime.log"))) {
          if (!Instant.now().isBefore(nextReport)) nextReport = reportOwners(work);
          TimeUnit.SECONDS.sleep(15);
          continue;
        }
        var argv = new ArrayList<>(List.of("python3", System.getProperty("dynamis.texture.lockWrapper", WRAPPER), "--"));
        argv.addAll(command);
        argv.add(marker.toString());
        var child = new ProcessBuilder(argv).inheritIO().start();
        try {
          while (!child.waitFor(15, TimeUnit.SECONDS)) {
            if (!Files.exists(marker) && !Instant.now().isBefore(nextReport)) nextReport = reportOwners(work);
          }
        } catch (InterruptedException interrupted) {
          // Keep the owning foreground step alive until the codec finishes and releases the lock.
          child.onExit().join();
          Thread.currentThread().interrupt();
          throw interrupted;
        }
        if (child.exitValue() == 0) return;
        if (!timed || child.exitValue() != 75) throw new IOException("foreground job exited " + child.exitValue());
        // Load rose between the outside check and acquisition. The child exited, releasing the lock.
        Files.deleteIfExists(marker);
        if (!Instant.now().isBefore(nextReport)) nextReport = reportOwners(work);
        TimeUnit.SECONDS.sleep(15);
      }
    } finally {
      Files.deleteIfExists(marker);
    }
  }

  private static Instant reportOwners(Path work) throws Exception {
    var process = new ProcessBuilder("lsof", LOCK.toString()).redirectErrorStream(true).start();
    String output = Instant.now() + " lsof " + LOCK + "\n" + new String(process.getInputStream().readAllBytes());
    process.waitFor();
    Files.writeString(work.resolve("lock-waits.log"), output, java.nio.file.StandardOpenOption.CREATE,
        java.nio.file.StandardOpenOption.APPEND);
    System.err.print(output);
    return Instant.now().plus(Duration.ofMinutes(30));
  }

  static List<String> javaCommand(String type, String... args) {
    var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
    for (String property : List.of("dynamis.texture.referenceCache", "dynamis.texture.lockWrapper")) {
      String value = System.getProperty(property);
      if (value != null) command.add("-D" + property + "=" + value);
    }
    command.addAll(List.of("-cp", System.getProperty("java.class.path"), type));
    command.addAll(List.of(args));
    return command;
  }
}
