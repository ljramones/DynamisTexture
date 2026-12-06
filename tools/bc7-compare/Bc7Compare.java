import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Reproduces the external encoder from its pinned upstream sources. */
public final class Bc7Compare {
  static final String REVISION = "b9438627eef73a1157e84201b6fa6eb2ffd6d9f0";
  static final String URL = "https://github.com/richgel999/bc7enc_rdo.git";

  public static void main(String[] args) throws Exception {
    if (Arrays.equals(args, new String[]{"--build-reference"})) {
      buildReference(onPath("ispc"));
    } else if (Arrays.equals(args, new String[]{"--build-reference", "--cpp-only"})) {
      buildReference(false);
    } else {
      throw new IllegalArgumentException("Usage: --build-reference [--cpp-only]");
    }
  }

  private static boolean onPath(String command) {
    return Arrays.stream(System.getenv("PATH").split(java.io.File.pathSeparator))
        .map(dir -> Path.of(dir, command)).anyMatch(Files::isExecutable);
  }

  private static void buildReference(boolean ispc) throws Exception {
    Path root = Path.of(System.getProperty("user.home"), ".cache", "dynamis-texture",
        "bc7enc_rdo", REVISION);
    Path source = root.resolve("source");
    Files.createDirectories(root);
    if (!Files.exists(source)) {
      run(root, "git", "clone", "--no-checkout", URL, source.toString());
    }
    run(source, "git", "checkout", "--detach", REVISION);
    run(source, "git", "diff", "--exit-code", "HEAD");
    if (ispc && System.getProperty("os.arch").equals("aarch64")
        && System.getProperty("os.name").equals("Mac OS X")) {
      for (String target : java.util.List.of("neon-i32x4", "neon-i32x8")) {
        Path build = Files.createDirectories(root.resolve(target));
        run(build, "ispc", source.resolve("bc7e.ispc").toString(), "--arch=aarch64",
            "--target=" + target, "-O2", "--opt=fast-math", "--opt=disable-assertions",
            "-o", build.resolve("bc7e.o").toString(), "-h", build.resolve("bc7e_ispc.h").toString());
        configure(root, source, build, false, true);
      }
      return;
    }
    configure(root, source, Files.createDirectories(root.resolve(ispc ? "ispc" : "cpp")), ispc, false);
  }

  private static void configure(Path root, Path source, Path build, boolean ispc, boolean neon)
      throws Exception {
    var configure = new java.util.ArrayList<>(java.util.List.of("cmake", "-S", source.toString(), "-B", build.toString(),
        "-G", "Unix Makefiles", "-DCMAKE_BUILD_TYPE=Release",
        "-DCMAKE_POLICY_VERSION_MINIMUM=3.5", "-DSUPPORT_BC7E=" + (ispc ? "TRUE" : "FALSE")));
    if (System.getProperty("os.name").equals("Linux")) {
      configure.add("-DCMAKE_CXX_FLAGS=-include cstdint");
      configure.add("-DCMAKE_EXE_LINKER_FLAGS=-no-pie");
    }
    if (neon) {
      // Retain upstream's executable target, source list and release flags. Supply the
      // matching feature define and generated object externally to bypass its x86-only ISPC rule.
      configure.add("-DCMAKE_CXX_FLAGS=-DSUPPORT_BC7E=1 -I\"" + build + "\"");
      configure.add("-DCMAKE_EXE_LINKER_FLAGS=\"" + build.resolve("bc7e.o") + "\"");
    }
    run(root, configure.toArray(String[]::new));
    run(build, "make", "VERBOSE=1", "-j" + Runtime.getRuntime().availableProcessors());
    System.out.println("Built " + build.resolve("bc7enc") + " SUPPORT_BC7E=" + (ispc || neon));
  }

  private static void run(Path directory, String... command) throws Exception {
    System.out.println(directory + " $ " + String.join(" ", command));
    int status = new ProcessBuilder(command).directory(directory.toFile()).inheritIO()
        .start().waitFor();
    if (status != 0) {
      throw new IOException(command[0] + " exited with " + status);
    }
  }
}
