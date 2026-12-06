import java.lang.foreign.MemorySegment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.dynamisengine.texture.bc.*;
import org.dynamisengine.texture.ktx2.VkFormat;

/** G2 compares exact squared errors, multiplied by 35 squared. Report SNORM separately. */
public final class ScalarGate {
  public static void main(String[] args) throws Exception {
    if (args.length != 3) {
      throw new IllegalArgumentException("usage: ScalarGate.java CORPUS ROOT M1_BC7_BLOCK_DIRECTORY");
    }
    Path root = Path.of(args[1]);
    var hashes = Files.readAllLines(TextureInputs.HASHES);
    var rows = new java.util.ArrayList<String>();
    rows.add("format,image,java,amd_s0,rgbcx_hl,rgbcx_hr5,rgbcx_hr10,rgbcx_hr20,rgbcx_hr40");
    StringBuilder normals = new StringBuilder("image,format,mean_deg,p99_deg,max_deg\n");
    long[][] totals = new long[2][5];
    boolean pass = true;
    for (var entry : Corpus.verify(TextureInputs.MANIFEST, Path.of(args[0]))) {
      for (var input : TextureInputs.derive(entry)) {
        if (input.channels() == 4) {
          continue;
        }
        input.verify(hashes);
        String name = input.stem();
        String format = name.substring(0, name.indexOf('-'));
        var java = MemorySegment.ofArray(Files.readAllBytes(root.resolve("java/" + name + "-BEST.blocks")));
        var vk = BlockEncoder.vkFormat(input.format(), input.image(), AlphaPolicy.NONE);
        long best = TextureMetrics.exact(input, java);
        long amd = reference(root, name, "amd-s0", vk, input);
        StringBuilder row = new StringBuilder(format + "," + input.name() + "," + best + "," + amd);
        if (input.signed()) {
          row.append(",,,,,");
        } else {
          pass &= best <= amd;
          int i = 0;
          for (String level : List.of("hl", "hr5", "hr10", "hr20", "hr40")) {
            long error = reference(root, name, "rgbcx-" + level, vk, input);
            totals[input.channels() - 1][i++] += error;
            pass &= best <= error;
            row.append(',').append(error);
          }
        }
        System.out.println(row);
        rows.add(row.toString());
        if (input.category().equals("normal")) {
          byte[] reference = CorpusImage.pixels(entry.path());
          byte[] decoded = BlockDecoder.decode(vk, java, CorpusImage.SIZE, CorpusImage.SIZE).pixels().toArray(CorpusImage.BYTE);
          appendAngles(normals, entry.name(), format, TextureMetrics.angles(reference, decoded, 2, input.signed()));
          if (!input.signed()) {
            byte[] one = Files.readAllBytes(Path.of(args[2], entry.name() + "-java-BEST-one.bc7"));
            byte[] all = Files.readAllBytes(Path.of(args[2], entry.name() + "-java-BEST-all.bc7"));
            if (!Arrays.equals(one, all)) {
              throw new IllegalStateException("M1 normal regression " + entry.name());
            }
            appendAngles(normals, entry.name(), "BC7", TextureMetrics.angles(reference, CorpusImage.decode(all), 4, false));
          }
        }
      }
    }
    Files.write(root.resolve("g2.csv"), rows);
    Files.writeString(root.resolve("normals.csv"), normals);
    System.out.println(normals);
    System.out.println("BC4 totals " + Arrays.toString(totals[0]) + "; BC5 totals " + Arrays.toString(totals[1]));
    if (!pass) {
      throw new IllegalStateException("G2 failed; stop before merge");
    }
  }

  private static long reference(Path root, String name, String setting, VkFormat vk, TextureInputs input)
      throws Exception {
    var dds = ReferenceDds.read(root.resolve("ref/" + name + "-" + setting + "-quality.dds"));
    if (dds.format() != vk || dds.width() != CorpusImage.SIZE || dds.height() != CorpusImage.SIZE) {
      throw new IllegalArgumentException("wrong DDS for " + name + " " + setting);
    }
    return TextureMetrics.exact(input, dds.blocks());
  }

  private static void appendAngles(StringBuilder out, String name, String format, TextureMetrics.Angles a) {
    out.append(name).append(',').append(format).append(',').append(a.mean()).append(',')
        .append(a.p99()).append(',').append(a.max()).append('\n');
  }
}
