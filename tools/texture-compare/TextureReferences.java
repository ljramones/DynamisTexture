import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Runs one external reference setting on all applicable, verified corpus inputs. */
public final class TextureReferences {
  public static void main(String[] args) throws Exception {
    if (args.length < 6) {
      throw new IllegalArgumentException("usage: ROOT BC1|BC2|BC3|BC4|BC4_S|BC5|BC5_S "
          + "rgbcx|amd SETTING quality|one|all COMMAND [ARGS...]");
    }
    Path root = Path.of(args[0]).toAbsolutePath();
    String format = args[1], tool = args[2], setting = args[3], threads = args[4];
    boolean amd = tool.equals("amd");
    boolean timed = !threads.equals("quality");
    if ((!amd && !tool.equals("rgbcx")) || (amd && timed)
        || (timed && !List.of("one", "all").contains(threads))) {
      throw new IllegalArgumentException("unsupported tool/timing combination");
    }
    List<String> prefix = Arrays.asList(args).subList(5, args.length);
    boolean docker = amd && Path.of(prefix.getFirst()).getFileName().toString().equals("docker");
    if (timed && System.getenv("DYNAMISGPU_BENCHMARK_LOCK_FD") == null) {
      throw new IllegalStateException("timing requires the shared benchmark lock wrapper");
    }
    Path dest = Files.createDirectories(root.resolve("ref"));
    var manifest = Files.readAllLines(TextureInputs.HASHES);
    for (String row : manifest.subList(1, manifest.size())) {
      String stem = row.split("\t")[0];
      String image = System.getProperty("dynamis.texture.image");
      if (!stem.startsWith(format + "-") || (image != null && !stem.equals(format + "-" + image))) {
        continue;
      }
      String input = "inputs/" + stem.replace("_S-", "-") + ".png";
      Path png = root.resolve(input);
      String sourceHash = TextureInputs.pngDigest(png, format, stem.contains("_S-"));
      if (!row.endsWith("\t" + sourceHash)) {
        throw new IOException("reference input digest mismatch: " + png);
      }
      String name = stem + "-" + tool + "-" + setting + "-" + threads;
      Path finalDds = dest.resolve(name + ".dds");
      if (Files.isRegularFile(finalDds) && (!timed || Files.isRegularFile(dest.resolve(name + ".wall-seconds")))) {
        continue;
      }
      String temporary = "ref/" + name + ".tmp.dds";
      var command = new ArrayList<>(prefix);
      if (amd) {
        command.addAll(List.of("-CompressionSpeed", setting.substring(1, 2), "-fd", format));
        if (format.equals("BC1")) {
          command.addAll(List.of("-RefineSteps", setting.substring(3)));
          if (stem.endsWith("-fern") || stem.endsWith("-grass")) {
            command.addAll(List.of("-DXT1UseAlpha", "1", "-AlphaThreshold", "128"));
          }
        }
      } else {
        command.addAll(List.of("-" + format.charAt(2), "-f", "-r", "-g", "-" + setting));
      }
      command.add(docker ? "/work/" + input : png.toString());
      command.add(docker ? "/work/" + temporary : root.resolve(temporary).toString());
      System.out.println(String.join(" ", command));
      var builder = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true)
          .redirectOutput(dest.resolve(name + ".log").toFile());
      if (threads.equals("one")) {
        builder.environment().put("OMP_NUM_THREADS", "1");
      }
      if (timed) {
        TimingLoad.awaitIdle(dest, name);
      }
      long start = timed ? System.nanoTime() : 0;
      int status = builder.start().waitFor();
      double wall = timed ? (System.nanoTime() - start) / 1.0e9 : 0;
      if (status != 0 || !Files.isRegularFile(root.resolve(temporary))) {
        throw new IOException("reference failed, see " + dest.resolve(name + ".log"));
      }
      Files.move(root.resolve(temporary), finalDds, StandardCopyOption.REPLACE_EXISTING);
      if (timed) {
        Path stamp = Files.createTempFile(dest, name, ".tmp");
        Files.writeString(stamp, Double.toString(wall));
        Files.move(stamp, dest.resolve(name + ".wall-seconds"), StandardCopyOption.ATOMIC_MOVE);
      }
    }
  }
}
