import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** One cache lookup and, on a miss, one locked foreground invocation of the pinned codec. */
public class HdrReferenceStep {
  private static final java.util.Set<String> verifiedContainers = new java.util.HashSet<>();
  static void obtain(Path work, String container, Path input, Path output, String operation)
      throws Exception {
    var cache = new ReferenceCache(input, operation);
    if (cache.restore(output)) return;
    if (!verifiedContainers.contains(container)) {
      verifyBinary(container);
      verifiedContainers.add(container);
    }
    SharedMachine.foreground(work, false, SharedMachine.javaCommand("HdrReferenceStep",
        work.toString(), container, input.toString(), output.toString(), operation));
  }

  public static void main(String[] args) throws Exception {
    Path work = Path.of(args[0]), input = Path.of(args[2]), output = Path.of(args[3]);
    String container = args[1], operation = args[4];
    SharedMachine.acquired(Path.of(args[5]), operation + " " + output.getFileName());
    var cache = new ReferenceCache(input, operation);
    if (cache.restore(output)) return;
    String remote = "/tmp/dt-hdr-" + cache.inputHash + "-" + operation;
    Path log = work.resolve(output.getFileName() + ".cli.log");
    run(List.of("docker", "cp", input.toString(), container + ":" + remote + "-in.dds"), log);
    var command = new ArrayList<>(List.of("docker", "exec", container, "/opt/amd/compressonatorcli-bin", "-fd"));
    if (operation.equals("decode-113")) {
      command.add("ARGB_16F");
    } else {
      command.add(operation.startsWith("encode-96") ? "BC6H_SF" : "BC6H");
      command.add("-Quality");
      command.add(Float.toString(Float.parseFloat(operation.substring(operation.indexOf("-q") + 2))));
    }
    command.add(remote + "-in.dds");
    command.add(remote + "-out.dds");
    run(command, log);
    Path copied = Files.createTempFile(work, ".reference-export-", ".dds");
    try {
      run(List.of("docker", "cp", container + ":" + remote + "-out.dds", copied.toString()), log);
      cache.publish(copied);
      cache.restore(output);
    } finally {
      Files.deleteIfExists(copied);
    }
  }

  private static void run(List<String> command, Path log) throws Exception {
    var child = new ProcessBuilder(command).redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile())).start();
    if (child.waitFor() != 0) throw new IOException("reference failed; see " + log);
  }

  private static void verifyBinary(String container) throws Exception {
    var child = new ProcessBuilder("docker", "exec", container, "sha256sum", "/opt/amd/compressonatorcli-bin")
        .redirectErrorStream(true).start();
    String output = new String(child.getInputStream().readAllBytes());
    if (child.waitFor() != 0 || !output.startsWith(ReferenceCache.BINARY + " ")) {
      throw new IOException("unexpected Compressonator binary: " + output);
    }
  }
}
