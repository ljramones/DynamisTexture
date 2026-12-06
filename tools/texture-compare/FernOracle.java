import java.nio.file.Path;
import org.dynamisengine.texture.bc.FernModeProbe;

/** Compares the best same-mode Java candidate with each reference mode 4, 5 or 7 block. */
public final class FernOracle {
  public static void main(String[] args) throws Exception {
    var entry = Corpus.verify(Path.of(args[0]), Path.of(args[1])).stream()
        .filter(row -> row.name().equals("fern")).findFirst().orElseThrow();
    Path dir = Path.of(args[2]);
    String prefix = "fern-ispc-u6-all";
    byte[] blocks = CorpusImage.dds(dir.resolve(prefix + ".dds"));
    CorpusImage.verifyReference(dir, prefix, CorpusImage.decode(blocks));
    FernModeProbe.measure(CorpusImage.pixels(entry.path()), blocks);
  }
}
