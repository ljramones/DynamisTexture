import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;

/** Generates D4's DDS and decoded planes with the two pinned command-line references. */
public final class ReferenceFixtures {
  private static final Path INPUT = Path.of("src/test/resources/fixtures");

  public static void main(String[] args) throws Exception {
    if (args.length < 3) {
      throw new IllegalArgumentException("usage: ReferenceFixtures.java WORK BC7ENC COMPRESSONATOR [prefix args...]");
    }
    Path work = Files.createDirectories(Path.of(args[0]).toAbsolutePath());
    Path rgbcx = Files.createDirectories(work.resolve("rgbcx"));
    Path amd = Files.createDirectories(work.resolve("amd"));
    List<String> bc7enc = List.of(args[1]);
    List<String> compressonator = Arrays.asList(args).subList(2, args.length);
    for (String crop : List.of("albedo", "normal", "cutout", "solids")) {
      String input = crop + ".png";
      if (crop.equals("solids")) {
        solids(work.resolve(input));
      } else {
        Path original = crop.equals("cutout") ? INPUT.resolve("mip/plant-leaves.png") : INPUT.resolve("bc7/" + input);
        Files.copy(original, work.resolve(input), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      }
      for (String type : List.of("BC1", "BC1-opaque", "BC3", "BC4", "BC5")) {
        String stem = rgbcx.getFileName() + "/" + crop + "-" + type;
        var flags = new ArrayList<>(List.of("-" + type.charAt(2), "-r", "-f"));
        if (type.equals("BC1-opaque")) flags.add("-b");
        flags.addAll(List.of(input, stem + ".dds", stem + ".png"));
        run(work, bc7enc, flags);
      }
      for (String type : List.of("BC1", "BC1-alpha", "BC2", "BC3", "BC4", "BC5", "BC4_S", "BC5_S")) {
        String stem = amd.getFileName() + "/" + crop + "-" + type;
        var flags = new ArrayList<String>();
        if (type.equals("BC1-alpha")) flags.addAll(List.of("-AlphaThreshold", "128"));
        flags.addAll(List.of("-fd", type.equals("BC1-alpha") ? "BC1" : type, input, stem + ".dds"));
        run(work, compressonator, flags);
        String pixels = type.endsWith("_S") ? "RGBA_8888_S" : "ARGB_8888";
        run(work, compressonator, List.of("-fd", pixels, stem + ".dds", stem + "-decoded.dds"));
      }
    }
  }

  private static void run(Path work, List<String> executable, List<String> args) throws Exception {
    var command = new ArrayList<>(executable);
    command.addAll(args);
    System.out.println(String.join(" ", command));
    var builder = new ProcessBuilder(command).directory(work.toFile()).redirectErrorStream(true);
    builder.environment().put("OMP_NUM_THREADS", "1");
    var process = builder.start();
    byte[] output = process.getInputStream().readAllBytes();
    if (process.waitFor() != 0) {
      throw new IOException(String.join(" ", command) + "\n" + new String(output, java.nio.charset.StandardCharsets.UTF_8));
    }
  }

  private static void solids(Path path) throws IOException {
    var image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < 64; y++) {
      for (int x = 0; x < 64; x++) {
        int code = x / 4 + 16 * (y / 4);
        int alpha = switch (code % 4) { case 0 -> 0; case 1 -> 128; default -> 255; };
        image.setRGB(x, y, (alpha << 24) | (code << 16) | (((code * 37) & 255) << 8) | (255 - code));
      }
    }
    ImageIO.write(image, "png", path.toFile());
  }
}
