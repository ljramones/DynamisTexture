import java.lang.foreign.Arena;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;

/** Prepares identical binary16 inputs for the Java and Compressonator quality sweeps. */
public class HdrInputs {
  public static void main(String[] args) throws Exception {
    Path out = Files.createDirectories(Path.of(args[1]));
    var layout = ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    var half = ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    for (var item : Corpus.verify(Path.of("tools/corpus/corpus.tsv"), Path.of(args[0]), true)) {
      try (var arena = Arena.ofConfined()) {
        Image image = ImageDecoders.decode(item.path(), DecodeOptions.defaults()).image();
        int count = image.width() * image.height();
        float[] values = new float[count * 3];
        for (int i = 0; i < count; i++) {
          for (int c = 0; c < 3; c++) values[3*i+c] = image.pixels().get(layout, 16L*i+4*c);
        }
        Arrays.sort(values);
        float median = (float) ((values[values.length/2-1] + (double) values[values.length/2]) * .5);
        for (boolean signed : new boolean[]{false, true}) {
          var data = arena.allocate(8L * count, 8);
          int clamped = 0;
          for (int i = 0; i < count; i++) {
            boolean clipped = false;
            for (int c = 0; c < 3; c++) {
              float v = image.pixels().get(layout, 16L*i+4*c) - (signed ? median : 0);
              float stored = Math.clamp(v, signed ? -65504f : 0f, 65504f);
              clipped |= stored != v;
              data.set(half, 8L*i+2*c, Float.floatToFloat16(stored));
            }
            data.set(half, 8L*i+6, (short) 0x3c00);
            if (clipped) clamped++;
          }
          var source = new Image(image.width(), image.height(), PixelFormat.RGBA16_SFLOAT,
              image.colorSpace(), 8L * image.width(), data);
          String name = item.name() + (signed ? "-sf" : "-uf");
          FloatDds.write(out.resolve(name + ".dds"), source);
          System.out.printf(Locale.ROOT, "%s,%.9g,%d%n", name, signed ? median : 0, clamped);
        }
      }
    }
  }
}
