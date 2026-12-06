import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.dynamisengine.texture.bc.AlphaPolicy;
import org.dynamisengine.texture.bc.BlockEncoder;
import org.dynamisengine.texture.bc.BlockFormat;
import org.dynamisengine.texture.bc.BlockQuality;
import org.dynamisengine.texture.bc.BlockSettings;

/** Encodes base levels in one JVM. The quality gate collects no timings. */
public final class JavaRuns {
  public static void main(String[] args) throws Exception {
    if (args.length < 5 || args.length > 6) {
      throw new IllegalArgumentException("Usage: JavaRuns.java manifest corpus output gate|time|best-time|lower-time one|all [image]");
    }
    var corpus = Corpus.verify(Path.of(args[0]), Path.of(args[1]));
    Path dest = Files.createDirectories(Path.of(args[2]));
    var qualities = switch (args[3]) {
      case "time" -> List.of(BlockQuality.values());
      case "lower-time" -> List.of(BlockQuality.FAST, BlockQuality.BALANCED);
      case "best-time", "gate" -> List.of(BlockQuality.BEST);
      default -> throw new IllegalArgumentException("expected gate, time, best-time or lower-time");
    };
    boolean timed = !args[3].equals("gate");
    int threads = switch (args[4]) {
      case "one" -> 1;
      case "all" -> Runtime.getRuntime().availableProcessors();
      default -> throw new IllegalArgumentException("one or all required");
    };
    for (var entry : corpus) {
      if (args.length == 6 && !entry.name().equals(args[5])) {
        continue;
      }
      byte[] source = CorpusImage.pixels(entry.path());
      var img = CorpusImage.image(source);
      for (var quality : qualities) {
        var settings = new BlockSettings(quality, entry.alpha() ? AlphaPolicy.PRESERVE
            : AlphaPolicy.NONE, threads);
        String name = entry.name() + "-java-" + quality + "-" + args[4];
        System.out.println("Encoding " + name);
        if (timed) {
          TimingLoad.awaitIdle(dest, name);
        }
        long[] samples = new long[7];
        byte[] blocks = null;
        for (int i = timed ? -3 : 6; i < 7; i++) {
          long start = timed ? System.nanoTime() : 0;
          var encoded = BlockEncoder.encode(img, BlockFormat.BC7, settings);
          if (timed && i >= 0) {
            samples[i] = System.nanoTime() - start;
          }
          if (i == 6) {
            blocks = encoded.toArray(CorpusImage.BYTE);
          }
        }
        CorpusImage.verifyAlpha(source, CorpusImage.decode(blocks), entry.alpha());
        Files.write(dest.resolve(name + ".bc7"), blocks);
        if (timed) {
          Arrays.sort(samples);
          Files.writeString(dest.resolve(name + ".seconds"), Double.toString(samples[3] / 1.0e9));
        }
        System.out.println("Verified " + name);
      }
    }
  }
}
