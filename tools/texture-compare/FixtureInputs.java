import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Converts raw source samples into the small, distributable BC7 conformance inputs. */
public final class FixtureInputs {
  public static void main(String[] args) throws Exception {
    if (args.length == 3 && args[0].equals("--roughness")) {
      Raster samples = ImageIO.read(Path.of(args[1]).toFile()).getRaster();
      BufferedImage gray = new BufferedImage(64, 64, BufferedImage.TYPE_BYTE_GRAY);
      int max = (1 << samples.getSampleModel().getSampleSize(0)) - 1;
      for (int y = 0; y < 64; y++) {
        for (int x = 0; x < 64; x++) {
          int value = samples.getSample(256 + x, 320 + y, 0);
          gray.getRaster().setSample(x, y, 0, (value * 255 + max / 2) / max);
        }
      }
      ImageIO.write(gray, "png", Path.of(args[2]).toFile());
      return;
    }
    Path dest = Path.of(args[0]);
    Files.createDirectories(dest);
    crop(Path.of(args[1]), dest.resolve("albedo.png"));
    crop(Path.of(args[2]), dest.resolve("normal.png"));
    int[] alphas = {0, 128, 255};
    BufferedImage solids = new BufferedImage(480, 500, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < solids.getHeight(); y++) {
      for (int x = 0; x < solids.getWidth(); x++) {
        int number = (y / 4) * 120 + x / 4;
        int rgba;
        if (number < 17 * 17 * 17 * 3) {
          int alpha = alphas[number % 3];
          int index = number / 3;
          rgba = alpha << 24 | level(index / 289) << 16
              | level(index / 17 % 17) << 8 | level(index % 17);
        } else {
          int gray = Math.min(255, number - 17 * 17 * 17 * 3);
          rgba = 0xff000000 | 0x010101 * gray;
        }
        solids.setRGB(x, y, rgba);
      }
    }
    ImageIO.write(solids, "png", dest.resolve("solids.png").toFile());
  }

  private static int level(int code) {
    return (255 * code + 8) / 16;
  }

  private static void crop(Path input, Path output) throws Exception {
    Raster samples = ImageIO.read(input.toFile()).getRaster();
    BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < 64; y++) {
      for (int x = 0; x < 64; x++) {
        int rgb = 0;
        for (int c = 0; c < 3; c++) {
          int max = (1 << samples.getSampleModel().getSampleSize(c)) - 1;
          rgb = rgb << 8 | (samples.getSample(256 + x, 320 + y, c) * 255 + max / 2) / max;
        }
        image.setRGB(x, y, rgb);
      }
    }
    ImageIO.write(image, "png", output.toFile());
  }
}
