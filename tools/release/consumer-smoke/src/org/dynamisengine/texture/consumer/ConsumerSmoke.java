package org.dynamisengine.texture.consumer;

import java.lang.foreign.Arena;
import java.nio.file.Path;
import org.dynamisengine.texture.bc.BlockDecoder;
import org.dynamisengine.texture.cook.CookSettings;
import org.dynamisengine.texture.cook.TextureCooker;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.ktx2.Ktx2Reader;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Verifies colour and normal cooks through the installed module and the Khronos validator. */
public final class ConsumerSmoke {
  public static void main(String[] args) throws Exception {
    if (args.length != 4) {
      throw new IllegalArgumentException("expected leaf.png leaf.ktx2 normal.png normal.ktx2");
    }
    check(Path.of(args[0]), Path.of(args[1]), CookSettings.Usage.COLOR_CUTOUT,
        VkFormat.BC7_SRGB_BLOCK, PixelFormat.RGBA8_UNORM);
    check(Path.of(args[2]), Path.of(args[3]), CookSettings.Usage.NORMAL,
        VkFormat.BC5_UNORM_BLOCK, PixelFormat.RG8_UNORM);
  }

  private static void check(Path input, Path output, CookSettings.Usage usage,
      VkFormat expectedFormat, PixelFormat expectedPixels) throws Exception {
    TextureCooker.cookFile(input, output, CookSettings.defaults(usage));
    try (var arena = Arena.ofConfined()) {
      var texture = Ktx2Reader.read(output, arena);
      var format = texture.knownFormat().orElseThrow();
      if (format != expectedFormat) {
        throw new IllegalStateException(output + " expected " + expectedFormat + " but found " + format);
      }
      var image = BlockDecoder.decode(format, texture.levels().getFirst(), texture.width(), texture.height());
      if (image.width() != texture.width() || image.height() != texture.height()
          || image.format() != expectedPixels) {
        throw new IllegalStateException("unexpected decoded base level for " + output);
      }
    }
    var validator = new ProcessBuilder("ktx", "validate", "--warnings-as-errors", output.toString())
        .inheritIO().start();
    if (validator.waitFor() != 0) {
      throw new IllegalStateException("ktx validate rejected " + output);
    }
    System.out.println("Validated " + output.getFileName() + " as " + expectedFormat);
  }
}
