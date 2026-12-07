import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;
import org.dynamisengine.texture.bc.BlockDecoder;
import org.dynamisengine.texture.bc.Bc6ReferencePalette;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Writes seeded DX10 test blocks and compares complete decoder outputs in binary16 bits. */
public class Bc6Conformance {
  static final long SEED = 0x4449524543543344L;

  static void write(Path path, boolean signed, int width, int height, byte[] blocks) throws Exception {
    var dds = ByteBuffer.allocate(148 + blocks.length).order(ByteOrder.LITTLE_ENDIAN);
    dds.putInt(0, 0x20534444).putInt(4, 124).putInt(8, 0x81007);
    dds.putInt(12, height).putInt(16, width).putInt(20, blocks.length);
    dds.putInt(76, 32).putInt(80, 4).putInt(84, 0x30315844).putInt(108, 0x1000);
    dds.putInt(128, signed ? 96 : 95).putInt(132, 3).putInt(140, 1);
    dds.position(148).put(blocks);
    Files.write(path, dds.array());
  }

  public static void main(String[] args) throws Exception {
    if (args[0].equals("random")) {
      byte[] blocks = new byte[16 * 100_000];
      new Random(SEED).nextBytes(blocks);
      for (boolean signed : new boolean[]{false, true}) {
        write(Path.of(args[1], signed ? "random-sf.dds" : "random-uf.dds"), signed, 1600, 1000, blocks);
      }
      return;
    }
    if (args.length == 3) SharedMachine.acquired(Path.of(args[2]), "G8 " + Path.of(args[0]).getFileName());
    var dds = ReferenceDds.read(Path.of(args[0]));
    var actual = BlockDecoder.decode(dds.format(), dds.blocks(), dds.width(), dds.height());
    byte[] reference = Files.readAllBytes(Path.of(args[1]));
    var ref = ByteBuffer.wrap(reference).order(ByteOrder.LITTLE_ENDIAN);
    if (ref.getInt(84) != 113 || ref.getInt(12) != actual.height() || ref.getInt(16) != actual.width()
        || reference.length != 128 + actual.pixels().byteSize()) throw new IllegalArgumentException("reference DDS");
    var data = actual.pixels().asByteBuffer().order(ByteOrder.LITTLE_ENDIAN);
    System.out.println("sha256=" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
        .digest(actual.pixels().toArray(ValueLayout.JAVA_BYTE))));
    int[] blocks = new int[32], differences = new int[32], rgb = new int[32], alpha = new int[32];
    var diagnostic = new Bc6ReferencePalette();
    int unexplained = 0;
    int[] examples = new int[32];
    for (int by = 0; by < dds.height(); by += 4) {
      for (int bx = 0; bx < dds.width(); bx += 4) {
        int id = by / 4 * Math.ceilDiv(dds.width(), 4) + bx / 4;
        int tag = dds.blocks().get(ValueLayout.JAVA_BYTE, id * 16L) & 31;
        if ((tag & 3) < 2) tag &= 3;
        blocks[tag]++;
        int[] prediction = diagnostic.predict(dds.blocks(), id * 16L, dds.format() == VkFormat.BC6H_SFLOAT_BLOCK);
        boolean different = false;
        for (int y = by; y < Math.min(by + 4, dds.height()); y++) {
          for (int x = bx; x < Math.min(bx + 4, dds.width()); x++) {
            int p = (y * dds.width() + x) * 8;
            for (int c = 0; c < 4; c++) {
              int expected = ref.getShort(128 + p + 2*c) & 65535;
              int got = data.getShort(p + 2*c) & 65535;
              if (expected != prediction[((y - by) * 4 + (x - bx)) * 4 + c]) {
                if (unexplained++ < 6) System.out.printf("unexplained tag=%d block=%d x=%d y=%d c=%d AMD=%04x model=%04x%n", tag, id, x, y, c, expected, prediction[((y-by)*4+x-bx)*4+c]);
              }
              if (expected != got) {
                different = true;
                if (c == 3) alpha[tag]++; else rgb[tag]++;
                if (examples[tag]++ < 2) System.out.printf("tag=%d block=%d x=%d y=%d c=%d java=%04x amd=%04x%n",
                    tag, id, x, y, c, got, expected);
              }
            }
          }
        }
        if (different) differences[tag]++;
      }
    }
    System.out.println("unexplained=" + unexplained);
    for (int tag = 0; tag < 32; tag++) {
      if (blocks[tag] != 0) System.out.printf("%d,%d,%d,%d,%d%n", tag, blocks[tag], differences[tag], rgb[tag], alpha[tag]);
    }
    if (unexplained != 0) throw new IllegalStateException(unexplained + " unexplained decoder samples");
  }
}
