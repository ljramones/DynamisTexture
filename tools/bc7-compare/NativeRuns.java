import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Runs the original executable and retains its DDS, two unpacked planes and verbatim log. */
public final class NativeRuns {
  public static void main(String[] args) throws Exception {
    if (args.length != 7) {
      throw new IllegalArgumentException("Usage: NativeRuns.java manifest corpus output "
          + "bc7enc ispc|cpp highest|lower|all one|all");
    }
    var corpus = Corpus.verify(Path.of(args[0]), Path.of(args[1]));
    Path dest = Files.createDirectories(Path.of(args[2])).toAbsolutePath();
    Path binary = Path.of(args[3]).toAbsolutePath();
    boolean ispc = switch (args[4]) {
      case "ispc" -> true;
      case "cpp" -> false;
      default -> throw new IllegalArgumentException("encoder");
    };
    int last = ispc ? 6 : 4;
    int first = switch (args[5]) {
      case "highest" -> last;
      case "all", "lower" -> 0;
      default -> throw new IllegalArgumentException("levels");
    };
    if (args[5].equals("lower")) {
      last--;
    }
    for (var image : corpus) {
      for (int u = first; u <= last; u++) {
        encode(image, args[4], u, args[6], binary, dest);
      }
    }
  }

  static void encode(Corpus image, String encoder, int u, String threads, Path binary, Path dest)
      throws Exception {
    String prefix = image.name() + "-" + encoder + "-u" + u + "-" + threads;
    List<String> command = List.of(binary.toString(), encoder.equals("ispc") ? "-U" : "-C", "-u" + u,
        image.path().toString(), prefix + ".dds", prefix + ".png");
    var pb = new ProcessBuilder(command).directory(dest.toFile()).redirectErrorStream(true)
        .redirectOutput(dest.resolve(prefix + ".log").toFile());
    if (threads.equals("one")) {
      pb.environment().put("OMP_NUM_THREADS", "1");
    } else if (threads.equals("all")) {
      pb.environment().remove("OMP_NUM_THREADS");
    } else {
      throw new IllegalArgumentException("threads");
    }
    System.out.println(String.join(" ", command));
    TimingLoad.awaitIdle(dest, prefix);
    long start = System.nanoTime();
    int status = pb.start().waitFor();
    double wall = (System.nanoTime() - start) / 1.0e9;
    if (status != 0 || !Files.exists(dest.resolve(prefix + "_alpha.png"))) {
      throw new IllegalStateException("missing reference result or failed command: " + prefix);
    }
    Files.writeString(dest.resolve(prefix + ".wall-seconds"), Double.toString(wall));
  }
}
