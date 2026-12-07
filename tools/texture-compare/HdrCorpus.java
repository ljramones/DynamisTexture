import java.lang.foreign.Arena;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.DecodeLimits;

/** Offline checksums, dimensions and Rec.709 linear luminance for the six CC0 panoramas. */
public class HdrCorpus {
  public static void main(String[] args) throws Exception {
    for (var entry : Corpus.verify(Path.of("tools/corpus/corpus.tsv"), Path.of(args[0]), true)) {
      try (var arena = Arena.ofConfined()) {
        var img = ImageDecoders.decode(entry.path(), new DecodeOptions(DecodeLimits.DEFAULT,
            Optional.empty(), arena)).image();
        if (img.width() != 2048 || img.height() != 1024) throw new IllegalArgumentException(entry.name());
        var pixels = img.pixels();
        var f32 = ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
        double[] y = new double[2048 * 1024];
        for (int i = 0; i < y.length; i++) {
          long at = 16L * i;
          y[i] = .2126 * pixels.get(f32, at) + .7152 * pixels.get(f32, at + 4) + .0722 * pixels.get(f32, at + 8);
        }
        Arrays.sort(y);
        System.out.printf(Locale.ROOT, "%s %.9g %.9g %.9g%n", entry.name(), y[y.length - 1],
            (y[y.length / 2 - 1] + y[y.length / 2]) / 2, y[(y.length - 1) / 100]);
      }
    }
  }
}
