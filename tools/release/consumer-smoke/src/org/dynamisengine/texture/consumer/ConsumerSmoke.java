package org.dynamisengine.texture.consumer;

import java.lang.foreign.Arena;
import java.nio.file.Path;
import org.dynamisengine.texture.bc.BlockDecoder;
import org.dynamisengine.texture.cook.CookSettings;
import org.dynamisengine.texture.cook.TextureCooker;
import org.dynamisengine.texture.ktx2.Ktx2Reader;

/** Cooks a real fixture through the installed module and checks it with the Khronos validator. */
public final class ConsumerSmoke {
  public static void main(String[] args) throws Exception {
    if (args.length != 2) {
      throw new IllegalArgumentException("expected input PNG and output KTX2 paths");
    }
    var output = Path.of(args[1]);
    TextureCooker.cookFile(Path.of(args[0]), output, CookSettings.defaults(CookSettings.Usage.COLOR_CUTOUT));
    try (var arena = Arena.ofConfined()) {
      var texture = Ktx2Reader.read(output, arena);
      var image = BlockDecoder.decode(texture.knownFormat().orElseThrow(), texture.levels().getFirst(),
          texture.width(), texture.height());
      if (image.width() != texture.width() || image.height() != texture.height()) {
        throw new IllegalStateException("decoded level dimensions differ from the container");
      }
    }
    var validator = new ProcessBuilder("ktx", "validate", "--warnings-as-errors", output.toString())
        .inheritIO().start();
    if (validator.waitFor() != 0) {
      throw new IllegalStateException("ktx validate rejected " + output);
    }
  }
}
