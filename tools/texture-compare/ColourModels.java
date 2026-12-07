import java.lang.foreign.MemorySegment;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.dynamisengine.texture.bc.BlockFormat;

/** Stored-code NVIDIA and AMD models from pinned rgbcx.cpp, lines 382–389 and 2929–3001. */
final class ColourModels {
  enum Model { NVIDIA, AMD }

  static byte[] decode(MemorySegment blocks, int w, int h, BlockFormat format, Model model) {
    boolean bc3 = format == BlockFormat.BC3;
    boolean bc2 = format == BlockFormat.BC2;
    byte[] output = new byte[4 * w * h];
    int[][] palette = new int[4][3];
    int[] alpha = new int[8];
    long offset = 0;
    for (int y = 0; y < h; y += 4) {
      for (int x = 0; x < w; x += 4) {
        long alphas = 0;
        if (bc2 || bc3) {
          alphas = blocks.get(TextureMetrics.LE, offset);
          offset += 8;
        }
        if (bc3) {
          int a = (int) alphas & 255, b = (int) (alphas >>> 8) & 255;
          alpha[0] = a;
          alpha[1] = b;
          alpha[6] = 0;
          alpha[7] = 255;
          int d = a > b ? 7 : 5;
          for (int i = 1; i < d; i++) {
            alpha[1 + i] = ((d - i) * a + i * b) / d;
          }
          alphas >>>= 16;
        }
        long word = blocks.get(TextureMetrics.LE, offset);
        offset += 8;
        int a = (int) word & 65535, b = (int) (word >>> 16) & 65535;
        boolean four = bc2 || bc3 || a > b;
        for (int c = 0; c < 3; c++) {
          int shift = c == 0 ? 11 : c == 1 ? 5 : 0;
          boolean green = c == 1;
          int mask = green ? 63 : 31;
          int u = (a >>> shift) & mask, v = (b >>> shift) & mask;
          int p = green ? (u << 2 | u >>> 4) : (u << 3 | u >>> 2);
          int q = green ? (v << 2 | v >>> 4) : (v << 3 | v >>> 2);
          palette[0][c] = p;
          palette[1][c] = q;
          palette[2][c] = interpolate(model, green, !four, u, v, p, q);
          palette[3][c] = four ? interpolate(model, green, false, v, u, q, p) : 0;
        }
        int selectors = (int) (word >>> 32);
        for (int i = 0; i < 16; i++, selectors >>>= 2, alphas >>>= bc2 ? 4 : 3) {
          if (x + i % 4 >= w || y + i / 4 >= h) {
            continue;
          }
          int dst = 4 * ((y + i / 4) * w + x + i % 4);
          int index = selectors & 3;
          for (int c = 0; c < 3; c++) {
            output[dst + c] = (byte) palette[index][c];
          }
          output[dst + 3] = (byte) (bc2 ? (alphas & 15) * 17 : bc3 ? alpha[(int) alphas & 7] : !four && index == 3 ? 0 : 255);
        }
      }
    }
    return output;
  }

  private static int interpolate(Model model, boolean green, boolean half, int u, int v, int p, int q) {
    if (model == Model.AMD) {
      return half ? (p + q + 1) / 2 : (43 * p + 21 * q + 32) / 64;
    }
    if (green) {
      int diff = q - p;
      return (256 * p + diff / 4 + 128 + (half ? 128 : 80) * diff) / 256;
    }
    return half ? (u + v) * 33 / 8 : (2 * u + v) * 22 / 8;
  }

  /** Check the pinned tool's actual DX10 blocks and the corresponding separately unpacked PNGs. */
  public static void main(String[] args) throws Exception {
    Path output = Files.createDirectories(Path.of(args[1])).toAbsolutePath();
    for (String crop : new String[]{"bc7/albedo", "bc7/normal", "mip/plant-leaves"}) {
      Path png = Path.of("src/test/resources/fixtures/" + crop + ".png").toAbsolutePath();
      for (String format : new String[]{"1", "3"}) {
        for (Model model : Model.values()) {
          String name = png.getFileName() + "-" + format + "-" + model;
          Path dds = output.resolve(name + ".dds"), rgb = output.resolve(name + ".png");
          var pb = new ProcessBuilder(args[0], "-" + format, model == Model.NVIDIA ? "-n" : "-m",
              "-f", png.toString(), dds.toString(), rgb.toString()).directory(output.toFile())
              .redirectErrorStream(true).redirectOutput(output.resolve(name + ".log").toFile());
          if (pb.start().waitFor() != 0) {
            throw new IllegalStateException("bc7enc failed for " + name);
          }
          var surface = ReferenceDds.read(dds);
          byte[] bytes = decode(surface.blocks(), surface.width(), surface.height(), format.equals("3") ? BlockFormat.BC3 : BlockFormat.BC1, model);
          var color = ImageIO.read(rgb.toFile()).getRaster();
          var alpha = ImageIO.read(output.resolve(name + "_alpha.png").toFile()).getRaster();
          for (int i = 0; i < bytes.length; i++) {
            int c = i % 4, x = i / 4 % surface.width(), y = i / 4 / surface.width();
            int expected = c == 3 ? alpha.getSample(x, y, 0) : color.getSample(x, y, c);
            if ((bytes[i] & 255) != expected) {
              throw new IllegalStateException(name + " byte " + i + " expected " + expected + " got " + (bytes[i] & 255));
            }
          }
          System.out.println("exact " + name);
        }
      }
    }
  }
}
