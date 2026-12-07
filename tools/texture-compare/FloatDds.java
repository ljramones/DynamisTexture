import java.io.IOException;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.Images;
import org.dynamisengine.texture.image.PixelFormat;

/** Writes single-level, little-endian DX10 R16G16B16A16_FLOAT inputs for Compressonator. */
public final class FloatDds {
  static void write(Path path, Image source) throws IOException {
    if (!source.format().isFloat()) throw new IllegalArgumentException("expected floating-point RGBA");
    Images.requireFinite(source);
    int pitch = Math.multiplyExact(source.width(), 8);
    var header = ByteBuffer.allocate(148).order(ByteOrder.LITTLE_ENDIAN);
    header.putInt(0, 0x20534444).putInt(4, 124).putInt(8, 0x100f);
    header.putInt(12, source.height()).putInt(16, source.width()).putInt(20, pitch);
    header.putInt(76, 32).putInt(80, 4).putInt(84, 0x30315844).putInt(108, 0x1000);
    header.putInt(128, 10).putInt(132, 3).putInt(140, 1);
    try (var channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
        StandardOpenOption.TRUNCATE_EXISTING)) {
      while (header.hasRemaining()) channel.write(header);
      var row = ByteBuffer.allocate(pitch).order(ByteOrder.LITTLE_ENDIAN);
      for (int y = 0; y < source.height(); y++) {
        if (source.format() == PixelFormat.RGBA16_SFLOAT) {
          row.put(source.pixels().asSlice(y * source.rowStride(), pitch).asByteBuffer());
        } else {
          for (int i = 0; i < pitch / 2; i++) {
            float v = source.pixels().get(ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN),
                y * source.rowStride() + 4L * i);
            row.putShort(Float.floatToFloat16(Math.clamp(v, -65504f, 65504f)));
          }
        }
        row.flip();
        while (row.hasRemaining()) channel.write(row);
        row.clear();
      }
    }
  }

  public static void main(String[] args) throws IOException {
    if (args.length != 2) throw new IllegalArgumentException("INPUT.hdr OUTPUT.dds");
    write(Path.of(args[1]), ImageDecoders.decode(Path.of(args[0]), DecodeOptions.defaults()).image());
  }
}
