import java.lang.foreign.MemorySegment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.dynamisengine.texture.bc.BlockFormat;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.image.Image;

/** Per-format input bytes, in row-major order. The manifest identifies both sign conventions. */
record TextureInputs(String name, BlockFormat format, boolean signed, boolean alpha, String category,
    byte[] pixels) {
  static final Path MANIFEST = Path.of("tools/corpus/corpus.tsv");
  static final Path HASHES = Path.of("tools/corpus/format-inputs.tsv");

  static List<TextureInputs> derive(Corpus entry) throws Exception {
    byte[] rgba = CorpusImage.pixels(entry.path());
    var result = new ArrayList<TextureInputs>();
    if (!entry.alpha() || entry.category().equals("cutout")) {
      result.add(new TextureInputs(entry.name(), BlockFormat.BC1, false, entry.alpha(), entry.category(), rgba));
    }
    if (entry.alpha()) {
      for (var format : List.of(BlockFormat.BC2, BlockFormat.BC3)) {
        result.add(new TextureInputs(entry.name(), format, false, true, entry.category(), rgba));
      }
    }
    boolean normal = entry.category().equals("normal");
    boolean albedo = entry.category().equals("albedo");
    if (!normal) {
      int channel = albedo ? 1 : entry.alpha() ? 3 : 0;
      addPlanes(result, entry, rgba, BlockFormat.BC4, channel, 1);
    }
    if (normal || albedo) {
      addPlanes(result, entry, rgba, BlockFormat.BC5, 0, 2);
    }
    return result;
  }

  private static void addPlanes(List<TextureInputs> list, Corpus entry, byte[] rgba, BlockFormat format,
      int first, int channels) {
    byte[] unorm = new byte[rgba.length / 4 * channels];
    byte[] snorm = new byte[unorm.length];
    for (int i = 0; i < unorm.length; i++) {
      byte v = rgba[i / channels * 4 + first + i % channels];
      unorm[i] = v;
      int numerator = (2 * (v & 255) - 255) * 127;
      snorm[i] = (byte) ((numerator + Integer.signum(numerator) * 127) / 255);
    }
    list.add(new TextureInputs(entry.name(), format, false, false, entry.category(), unorm));
    list.add(new TextureInputs(entry.name(), format, true, false, entry.category(), snorm));
  }

  String stem() {
    return format + (signed ? "_S-" : "-") + name;
  }

  Image image() {
    var layout = switch (format) {
      case BC4 -> signed ? PixelFormat.R8_SNORM : PixelFormat.R8_UNORM;
      case BC5 -> signed ? PixelFormat.RG8_SNORM : PixelFormat.RG8_UNORM;
      default -> PixelFormat.RGBA8_UNORM;
    };
    return new Image(CorpusImage.SIZE, CorpusImage.SIZE, layout,
        ColorSpace.LINEAR, (long) CorpusImage.SIZE * channels(), MemorySegment.ofArray(pixels));
  }

  int channels() {
    return switch (format) {
      case BC4 -> 1;
      case BC5 -> 2;
      default -> 4;
    };
  }

  String hashRow() throws Exception {
    String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pixels));
    return stem() + "\t" + digest;
  }

  void verify(List<String> hashes) throws Exception {
    if (!hashes.contains(hashRow())) {
      throw new IllegalStateException("derived input digest mismatch: " + stem());
    }
  }

  static String pngDigest(Path path, String format, boolean signed) throws Exception {
    byte[] rgba = CorpusImage.pixels(path);
    int channels = format.startsWith("BC4") ? 1 : format.startsWith("BC5") ? 2 : 4;
    byte[] data = channels == 4 ? rgba : new byte[rgba.length / 4 * channels];
    if (channels != 4) {
      for (int i = 0; i < data.length; i++) {
        int v = rgba[4 * (i / channels) + i % channels] & 255;
        int n = (2 * v - 255) * 127;
        data[i] = signed ? (byte) ((n + Integer.signum(n) * 127) / 255) : (byte) v;
      }
    }
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
  }

  // The references consume unsigned PNGs. For BC5 carry R and G without colour conversion.
  void writeReferencePng(Path directory) throws Exception {
    if (signed) {
      return;
    }
    int channels = channels();
    int pngChannels = channels == 4 ? 4 : 3;
    int size = CorpusImage.SIZE;
    byte[] raw = new byte[(size * pngChannels + 1) * size];
    int dst = 0;
    for (int y = 0; y < size; y++) {
      dst++;
      for (int x = 0; x < size; x++) {
        int at = (y * size + x) * channels;
        for (int c = 0; c < pngChannels; c++) {
          raw[dst++] = channels == 2 && c == 2 ? 0 : pixels[at + (channels == 1 ? 0 : c)];
        }
      }
    }
    Files.write(directory.resolve(stem() + ".png"), PrepareCorpus.png(raw, pngChannels));
  }

  public static void main(String[] args) throws Exception {
    if (args.length != 2) {
      throw new IllegalArgumentException("usage: TextureInputs.java CORPUS OUTPUT");
    }
    Path directory = Files.createDirectories(Path.of(args[1]));
    List<String> hashes = Files.readAllLines(HASHES);
    for (var entry : Corpus.verify(MANIFEST, Path.of(args[0]))) {
      for (var input : derive(entry)) {
        input.verify(hashes);
        input.writeReferencePng(directory);
      }
    }
  }
}
