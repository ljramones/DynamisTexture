package org.dynamisengine.texture.decode;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.dynamisengine.texture.image.Image;

/** Test-only inverse for normalized RGBE texels. Writes literal packets for each component plane. */
final class RgbeWriter {
  static byte[] crop(Image image, int x, int y, int w, int h) {
    var out = new ByteArrayOutputStream();
    out.writeBytes(("#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y " + h + " +X " + w + "\n")
        .getBytes(StandardCharsets.US_ASCII));
    var layout = ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    for (int j = 0; j < h; j++) {
      byte[][] planes = new byte[4][w];
      for (int i = 0; i < w; i++) {
        long at = (y + j) * image.rowStride() + (x + i) * 16L;
        float max = Math.max(image.pixels().get(layout, at),
            Math.max(image.pixels().get(layout, at + 4), image.pixels().get(layout, at + 8)));
        if (max == 0) continue;
        int exponent = Math.getExponent((double) max) + 129;
        planes[3][i] = (byte) exponent;
        for (int c = 0; c < 3; c++) {
          planes[c][i] = (byte) (int) Math.scalb((double) image.pixels().get(layout, at + c * 4), 136 - exponent);
        }
      }
      out.writeBytes(new byte[]{2, 2, (byte) (w >>> 8), (byte) w});
      for (byte[] plane : planes) {
        for (int i = 0; i < w; i += 128) {
          int n = Math.min(128, w - i);
          out.write(n);
          out.write(plane, i, n);
        }
      }
    }
    return out.toByteArray();
  }

  public static void main(String[] args) throws Exception {
    var image = ImageDecoders.decode(Path.of(args[0]), DecodeOptions.defaults()).image();
    Files.write(Path.of(args[1]), crop(image, 800, 240, 128, 128));
  }
}
