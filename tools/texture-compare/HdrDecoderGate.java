import java.nio.file.Files;
import java.nio.file.Path;

/** Retrieves the exact external decode before checking each corpus stream. */
public class HdrDecoderGate {
  public static void main(String[] args) throws Exception {
    Path root = Path.of(args[0]);
    HdrReferenceStep.verifyBinary(args[1]);
    try (var files = Files.list(root.resolve(args[2]))) {
      for (Path file : files.sorted().filter(f -> f.getFileName().toString().matches(args[3])).toList()) {
        String name = file.getFileName().toString().replace(".dds", "");
        Path decoded = file.resolveSibling(name + "-decoded.dds");
        HdrReferenceStep.obtain(root, args[1], file, decoded, "decode-113");
        System.out.println("file=" + name);
        SharedMachine.foreground(root, false,
            SharedMachine.javaCommand("Bc6Conformance", file.toString(), decoded.toString()));
      }
    }
  }
}
