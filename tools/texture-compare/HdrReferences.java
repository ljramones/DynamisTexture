import java.nio.file.Files;
import java.nio.file.Path;

/** Runs the pinned Linux reference only for quality; all timing is native Java. */
public class HdrReferences {
  public static void main(String[] args) throws Exception {
    Path root = Path.of(args[0]);
    String container = args[1];
    String work = "/tmp/" + root.getFileName();
    Files.createDirectories(root.resolve("amd"));
    run(root, "prepare", "docker", "exec", container, "mkdir", "-p", work);
    run(root, "inputs", "docker", "cp", root.resolve("inputs").toString(), container + ":" + work);
    for (String quality : args[2].split(",")) {
      try (var files = Files.list(root.resolve("inputs"))) {
        for (Path file : files.sorted().toList()) {
          String name = file.getFileName().toString().replace(".dds", "");
          String label = name + "-q" + quality;
          String block = work + "/" + label + ".dds";
          String decoded = work + "/" + label + "-decoded.dds";
          if (Files.isRegularFile(root.resolve("amd/" + label + "-decoded.dds"))) continue;
          run(root, label, "docker", "exec", container, "/opt/amd/compressonatorcli-bin", "-fd",
              name.endsWith("-sf") ? "BC6H_SF" : "BC6H", "-Quality", quality,
              work + "/inputs/" + file.getFileName(), block);
          run(root, label + "-decode", "docker", "exec", container, "/opt/amd/compressonatorcli-bin",
              "-fd", "ARGB_16F", block, decoded);
          for (String path : new String[]{block, decoded}) {
            run(root, "copy", "docker", "cp", container + ":" + path, root.resolve("amd").toString());
          }
          System.out.println(label);
        }
      }
    }
  }

  private static void run(Path root, String step, String... command) throws Exception {
    int status = new ProcessBuilder(command).redirectErrorStream(true)
        .redirectOutput(root.resolve(step + ".log").toFile()).start().waitFor();
    if (status != 0) throw new IllegalStateException(step + ": exit " + status);
  }
}
