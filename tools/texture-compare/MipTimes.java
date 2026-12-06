import java.lang.foreign.Arena;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.OptionalDouble;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.mip.MipGenerator;
import org.dynamisengine.texture.mip.MipSettings;

/** Measures the public full-chain API using the implementation on the supplied class path. */
public class MipTimes {
  private static volatile int witness;

  public static void main(String[] args) throws Exception {
    if (args.length != 5) {
      throw new IllegalArgumentException("Usage: MipTimes.java corpus results version one|all BOX|KAISER");
    }
    var corpus = Corpus.verify(Path.of("tools/corpus/corpus.tsv"), Path.of(args[0]));
    Path dest = Files.createDirectories(Path.of(args[1]));
    var filter = MipSettings.Filter.valueOf(args[4]);
    int workers = switch (args[3]) {
      case "one" -> 1;
      case "all" -> Runtime.getRuntime().availableProcessors();
      default -> throw new IllegalArgumentException("expected one or all");
    };
    for (Corpus entry : corpus) {
      String name = String.join("-", args[2], args[3], args[4], entry.name());
      Path output = dest.resolve(name + ".csv");
      if (Files.isRegularFile(output)) continue;
      boolean normal = entry.category().equals("normal");
      boolean data = normal || entry.category().equals("data");
      var image = ImageDecoders.decode(entry.path(), DecodeOptions.defaults()).image();
      if (data) image = image.withColorSpace(ColorSpace.LINEAR);
      var coverage = entry.category().equals("cutout") ? OptionalDouble.of(0.5) : OptionalDouble.empty();
      var settings = new MipSettings(filter, MipSettings.EdgeMode.CLAMP, !data, coverage, normal, workers);
      long[] samples = new long[7];
      TimingLoad.awaitIdle(dest, name);
      for (int run = -3; run < samples.length; run++) {
        try (var arena = Arena.ofConfined()) {
          long start = System.nanoTime();
          var chain = MipGenerator.generate(image, settings, arena);
          long elapsed = System.nanoTime() - start;
          var last = chain.levels().getLast();
          witness = last.pixels().get(ValueLayout.JAVA_BYTE, 0);
          if (run >= 0) samples[run] = elapsed;
        }
      }
      long[] sorted = samples.clone();
      Arrays.sort(sorted);
      String row = String.format(Locale.ROOT, "%s,%s,%s,%d,%d,%s%n", args[2], filter, entry.name(),
          workers, sorted[3], Arrays.toString(samples).replace(", ", " ").replace("[", "").replace("]", ""));
      Files.writeString(output, "version,filter,image,workers,median_ns,samples_ns\n" + row);
      System.out.print(row);
    }
  }
}
