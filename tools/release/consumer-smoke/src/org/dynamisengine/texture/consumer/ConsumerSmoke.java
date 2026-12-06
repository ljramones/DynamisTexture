package org.dynamisengine.texture.consumer;

import java.nio.file.Path;
import org.dynamisengine.texture.cook.CookSettings;
import org.dynamisengine.texture.cook.TextureCooker;

/** Cooks a real fixture through the installed module and checks it with the Khronos validator. */
public final class ConsumerSmoke {
  public static void main(String[] args) throws Exception {
    if (args.length != 2) {
      throw new IllegalArgumentException("expected input PNG and output KTX2 paths");
    }
    var output = Path.of(args[1]);
    TextureCooker.cookFile(Path.of(args[0]), output, CookSettings.defaults(CookSettings.Usage.COLOR_CUTOUT));
    var validator = new ProcessBuilder("ktx", "validate", "--warnings-as-errors", output.toString())
        .inheritIO().start();
    if (validator.waitFor() != 0) {
      throw new IllegalStateException("ktx validate rejected " + output);
    }
  }
}
