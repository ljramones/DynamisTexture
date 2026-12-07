import java.nio.file.Files;
import java.nio.file.Path;

/** Obtains cached encodes and decodes; the controller stays outside the shared lock. */
public class HdrReferences {
  public static void main(String[] args) throws Exception {
    Path root = Path.of(args[0]);
    String container = args[1];
    Path out = Files.createDirectories(root.resolve("amd"));
    HdrReferenceStep.verifyBinary(container);
    for (String quality : args[2].split(",")) {
      try (var files = Files.list(root.resolve("inputs"))) {
        for (Path input : files.sorted().toList()) {
          String name = input.getFileName().toString().replace(".dds", "");
          String label = name + "-q" + quality;
          Path blocks = out.resolve(label + ".dds");
          HdrReferenceStep.obtain(root, container, input, blocks, ReferenceCache.encode(name.endsWith("-sf"), quality));
          HdrReferenceStep.obtain(root, container, blocks, out.resolve(label + "-decoded.dds"), "decode-113");
          System.out.println(label);
        }
      }
    }
  }
}
