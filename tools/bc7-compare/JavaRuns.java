import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.dynamisengine.texture.bc.Bc7Encoder;
import org.dynamisengine.texture.bc.Bc7Settings;

/** Encodes base levels in one JVM. The quality gate collects no timings. */
public final class JavaRuns {
  public static void main(String[] args) throws Exception {
    if (args.length < 5 || args.length > 6) {
      throw new IllegalArgumentException("Usage: JavaRuns.java manifest corpus output gate|time|best-time one|all [image]");
    }
    var corpus = Corpus.verify(Path.of(args[0]), Path.of(args[1]));
    Path dest = Files.createDirectories(Path.of(args[2]));
    boolean timed = switch (args[3]) {
      case "time", "best-time" -> true;
      case "gate" -> false;
      default -> throw new IllegalArgumentException("gate or time required");
    };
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
      for (var quality : Bc7Settings.Quality.values()) {
        if (!args[3].equals("time") && quality != Bc7Settings.Quality.BEST) {
          continue;
        }
        var settings = new Bc7Settings(quality, entry.alpha() ? Bc7Settings.AlphaPolicy.PRESERVE
            : Bc7Settings.AlphaPolicy.NONE, threads);
        String name = entry.name() + "-java-" + quality + "-" + args[4];
        System.out.println("Encoding " + name);
        long[] samples = new long[7];
        byte[] blocks = null;
        for (int i = timed ? -3 : 6; i < 7; i++) {
          long start = timed ? System.nanoTime() : 0;
          var encoded = Bc7Encoder.encode(img, settings);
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
