package org.dynamisengine.texture.ktx2;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;

final class KtxFixtures {
  static final Path ROOT = Path.of("src/test/resources/fixtures");
  static final Path EXTERNAL = ROOT.resolve("ktx2/plant-leaves.ktx2");

  private KtxFixtures() {}

  static Stream<Arguments> cases() {
    var cases = Stream.<Arguments>builder();
    for (var format : VkFormat.values()) {
      for (int[] size : new int[][] {{1, 1}, {1, 7}, {13, 5}, {256, 256}}) {
        cases.add(Arguments.of(format, size[0], size[1], false));
        cases.add(Arguments.of(format, size[0], size[1], true));
      }
    }
    return cases.build();
  }

  static Ktx2Texture texture(VkFormat format, int width, int height, boolean full) {
    int w = width;
    int h = height;
    var levels = new ArrayList<MemorySegment>();
    while (true) {
      int bytes = switch (format) {
        case BC7_SRGB_BLOCK, BC7_UNORM_BLOCK -> ((w + 3) / 4) * ((h + 3) / 4) * 16;
        default -> w * h * 4;
      };
      byte[] data = new byte[bytes];
      for (int i = 0; i < bytes; i++) {
        data[i] = (byte) (i * 47 + levels.size());
      }
      levels.add(MemorySegment.ofArray(data));
      if (!full || w == 1 && h == 1) { break; }
      w = Math.max(1, w / 2);
      h = Math.max(1, h / 2);
    }
    return new Ktx2Texture(format.value(), width, height, levels, Map.of());
  }

  static byte[] write(Ktx2Texture texture) throws IOException {
    var stream = new ByteArrayOutputStream();
    Ktx2Writer.write(texture, stream);
    return stream.toByteArray();
  }
}
