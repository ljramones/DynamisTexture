import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.TreeMap;
import org.dynamisengine.texture.bc.BlockDecoder;

/** Selects one directly matching external decode per wire tag and signedness for offline CI. */
public class Bc6Witnesses {
  public static void main(String[] args) throws Exception {
    Path work = Path.of(args[0]);
    var output = new StringBuilder("# sign\ttag\tseeded block index\tencoded bytes\tCompressonator RGBA16F bytes\n");
    for (String sign : new String[]{"uf", "sf"}) {
      String name = "random-" + sign;
      var dds = ReferenceDds.read(work.resolve(name + ".dds"));
      byte[] amd = Files.readAllBytes(work.resolve(name + "-decoded.dds"));
      var rows = new TreeMap<Integer,String>();
      var hex = HexFormat.of();
      int columns = dds.width() / 4;
      for (int i = 0; i < dds.blocks().byteSize() / 16 && rows.size() < 18; i++) {
        var block = dds.blocks().asSlice(16L*i, 16);
        int tag = block.get(ValueLayout.JAVA_BYTE, 0) & 31;
        if ((tag & 3) < 2) tag &= 3;
        if (rows.containsKey(tag)) continue;
        byte[] rgba = new byte[128];
        for (int y = 0; y < 4; y++) {
          int pixel = (i / columns * 4 + y) * dds.width() + i % columns * 4;
          System.arraycopy(amd, 128 + pixel * 8, rgba, y * 32, 32);
        }
        if (Arrays.equals(rgba, BlockDecoder.decodeBlock(dds.format(), block))) {
          rows.put(tag, String.join("\t", sign, Integer.toString(tag), Integer.toString(i),
              hex.formatHex(block.toArray(ValueLayout.JAVA_BYTE)), hex.formatHex(rgba)));
        }
      }
      if (rows.size() != 18) throw new IllegalStateException("missing tag in " + sign);
      for (String row : rows.values()) output.append(row).append('\n');
    }
    Files.writeString(Path.of(args[1]), output);
  }
}
