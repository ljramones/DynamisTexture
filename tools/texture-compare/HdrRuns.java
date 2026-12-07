import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import org.dynamisengine.texture.bc.*;
import org.dynamisengine.texture.image.*;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Native BC6H corpus quality and locked timing measurements. */
public class HdrRuns {
  static Image source(Path file) throws Exception {
    byte[] dds = Files.readAllBytes(file);
    var header = ByteBuffer.wrap(dds).order(ByteOrder.LITTLE_ENDIAN);
    if (header.getInt(128) != 10) throw new IllegalArgumentException("expected DXGI 10");
    int width = header.getInt(16), height = header.getInt(12);
    return new Image(width, height, PixelFormat.RGBA16_SFLOAT, ColorSpace.LINEAR, 8L*width,
        MemorySegment.ofArray(dds).asSlice(148));
  }

  public static void main(String[] args) throws Exception {
    Path root = Path.of(args[0]);
    Path output = Files.createDirectories(root.resolve("java"));
    String task = args[1], level = args[2];
    int workers = args[3].equals("all") ? Runtime.getRuntime().availableProcessors() : Integer.parseInt(args[3]);
    boolean timed = task.equals("time");
    boolean worker = args.length == 6;
    if (worker) SharedMachine.acquired(Path.of(args[5]), task + " " + level + " " + args[3] + " " + args[4]);
    try (var files = Files.list(root.resolve("inputs"))) {
      for (Path file : files.sorted().toList()) {
        String name = file.getFileName().toString().replace(".dds", "");
        if (args.length > 4 && !name.matches(args[4])) continue;
        boolean signed = name.endsWith("-sf");
        var format = signed ? VkFormat.BC6H_SFLOAT_BLOCK : VkFormat.BC6H_UFLOAT_BLOCK;
        var family = signed ? BlockFormat.BC6H_SFLOAT : BlockFormat.BC6H_UFLOAT;
        String row = name + "-" + task + "-" + level + "-" + args[3];
        Path result = output.resolve(row + ".csv");
        if (Files.exists(result)) continue;
        if (!worker) {
          SharedMachine.foreground(root, timed, SharedMachine.javaCommand("HdrRuns", root.toString(),
              task, level, args[3], java.util.regex.Pattern.quote(name)));
          continue;
        }
        if (timed && !SharedMachine.lowLoad(root.resolve("uptime.log"))) System.exit(75);
        var source = source(file);
        MemorySegment blocks;
        long[] samples = new long[7];
        if (task.equals("amd")) {
          blocks = ReferenceDds.read(root.resolve("amd/" + name + "-q" + level + ".dds")).blocks();
        } else {
          var settings = new BlockSettings(BlockQuality.valueOf(level), workers);
          blocks = null;
          if (timed) {
            // Sample once inside the lock. Return to the controller for any idle wait.
            System.setProperty("dynamis.texture.idleTimeoutSeconds", "5");
            try {
              TimingLoad.awaitIdle(root, row);
            } catch (java.util.concurrent.TimeoutException busy) {
              System.exit(75);
            }
          }
          for (int i = timed ? -3 : 6; i < 7; i++) {
            long start = timed ? System.nanoTime() : 0;
            blocks = BlockEncoder.encode(source, family, settings);
            if (timed && i >= 0) samples[i] = System.nanoTime() - start;
          }
          if (!timed) Bc6Conformance.write(output.resolve(name + "-" + level + ".dds"), signed,
              source.width(), source.height(), blocks.toArray(ValueLayout.JAVA_BYTE));
        }
        var decoded = BlockDecoder.decode(format, blocks, source.width(), source.height());
        var metrics = HdrMetrics.score(source, decoded);
        long[] sorted = samples.clone();
        Arrays.sort(sorted);
        String line = String.format(Locale.ROOT, "%s,%s,%s,%d,%s,%.9f,%s%n", name, task, level, workers,
            metrics, sorted[3] / 1e9, Arrays.toString(samples).replace(", ", " "));
        Files.writeString(result, line);
        System.out.print(line);
      }
    }
  }
}
