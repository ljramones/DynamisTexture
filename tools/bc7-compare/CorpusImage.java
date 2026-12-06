import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import org.dynamisengine.texture.bc.BlockDecoder;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.DecodeLimits;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Raw stored bytes used by the comparison, including RGB underneath zero alpha. */
final class CorpusImage {
  static final int SIZE = 2048;
  static final int BLOCK_BYTES = SIZE * SIZE;
  static final ValueLayout.OfByte BYTE = ValueLayout.JAVA_BYTE;

  static byte[] pixels(Path path) throws Exception {
    try (Arena arena = Arena.ofConfined()) {
      var options = new DecodeOptions(DecodeLimits.DEFAULT, Optional.of(ColorSpace.LINEAR), arena);
      Image image = ImageDecoders.decode(path, options).image();
      if (image.width() != SIZE || image.height() != SIZE) {
        throw new IllegalArgumentException("expected 2K square: " + path);
      }
      if (image.format() == PixelFormat.RGBA8_UNORM) {
        return image.pixels().toArray(BYTE);
      }
      int channels = switch (image.format()) {
        case RGB8_UNORM -> 3;
        case R8_UNORM -> 1;
        default -> throw new IllegalArgumentException("expected eight-bit components: " + path);
      };
      byte[] rgba = new byte[SIZE * SIZE * 4];
      for (int i = 0; i < SIZE * SIZE; i++) {
        for (int c = 0; c < 3; c++) {
          rgba[4 * i + c] = image.pixels().get(BYTE, (long) i * channels + (channels == 1 ? 0 : c));
        }
        rgba[4 * i + 3] = (byte) 255;
      }
      return rgba;
    }
  }

  static Image image(byte[] source) {
    return new Image(SIZE, SIZE, PixelFormat.RGBA8_UNORM, ColorSpace.LINEAR, SIZE * 4L,
        MemorySegment.ofArray(source));
  }

  static byte[] decode(byte[] blocks) throws Exception {
    return BlockDecoder.decode(VkFormat.BC7_UNORM_BLOCK, MemorySegment.ofArray(blocks), SIZE, SIZE)
        .pixels().toArray(BYTE);
  }

  static byte[] dds(Path path) throws Exception {
    byte[] bytes = Files.readAllBytes(path);
    var h = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    if (bytes.length != BLOCK_BYTES + 148 || h.getInt(0) != 0x20534444 || h.getInt(4) != 124
        || h.getInt(12) != SIZE || h.getInt(16) != SIZE || h.getInt(76) != 32
        || h.getInt(84) != 0x30315844 || h.getInt(128) != 98 || h.getInt(132) != 3
        || h.getInt(140) != 1) {
      throw new IllegalArgumentException("invalid base-level DX10 BC7 DDS: " + path);
    }
    return Arrays.copyOfRange(bytes, 148, bytes.length);
  }

  static void verifyReference(Path dir, String prefix, byte[] decoded) throws Exception {
    byte[] rgb = pixels(dir.resolve(prefix + ".png"));
    byte[] alpha = pixels(dir.resolve(prefix + "_alpha.png"));
    for (int i = 0; i < rgb.length; i += 4) {
      rgb[i + 3] = alpha[i];
    }
    int mismatch = Arrays.mismatch(rgb, decoded);
    if (mismatch >= 0) {
      throw new IllegalStateException(prefix + ": independent decoder mismatch at byte " + mismatch);
    }
  }

  static void verifyAlpha(byte[] source, byte[] output, boolean preserve) {
    for (int y = 0; y < SIZE; y += 4) {
      for (int x = 0; x < SIZE; x += 4) {
        boolean binary = true;
        boolean different = false;
        for (int k = 0; k < 16; k++) {
          int at = 4 * ((y + k / 4) * SIZE + x + k % 4) + 3;
          int a = source[at] & 255;
          binary = binary && (a == 0 || a == 255);
          if (!preserve && (a != 255 || (output[at] & 255) < 254)) {
            throw new IllegalStateException("unused alpha out of range at byte " + at);
          }
          different = different || source[at] != output[at];
        }
        if (preserve && binary && different) {
          throw new IllegalStateException("binary alpha changed in block at " + x + "," + y);
        }
      }
    }
  }
}
