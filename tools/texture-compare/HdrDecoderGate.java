import java.nio.file.Files;
import java.nio.file.Path;

/** Validates each corpus stream with the CLI and rejects any unexplained sample. */
public class HdrDecoderGate {
  public static void main(String[] args) throws Exception {
    Path root = Path.of(args[0]);
    String container = args[1];
    try (var files = Files.list(root.resolve(args[2]))) {
      for (Path file : files.sorted().filter(f -> f.getFileName().toString().matches(args[3])).toList()) {
        String name = file.getFileName().toString().replace(".dds", "");
        Path decoded = file.resolveSibling(name + "-decoded.dds");
        if (!Files.exists(decoded)) {
          String remote = "/tmp/" + name;
          call(root, "docker", "cp", file.toString(), container + ":" + remote + ".dds");
          call(root, "docker", "exec", container, "/opt/amd/compressonatorcli-bin", "-fd", "ARGB_16F",
              remote + ".dds", remote + "-decoded.dds");
          call(root, "docker", "cp", container + ":" + remote + "-decoded.dds", decoded.toString());
        }
        System.out.println("file=" + name);
        Bc6Conformance.main(new String[]{file.toString(), decoded.toString()});
      }
    }
  }

  private static void call(Path root, String... command) throws Exception {
    if (new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(root.resolve("decode-cli.log").toFile())
        .start().waitFor() != 0) throw new IllegalStateException(String.join(" ", command));
  }
}
