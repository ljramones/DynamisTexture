package org.dynamisengine.texture.cook;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.dynamisengine.texture.image.Image;

/** Independent exact-fraction and reconstructed-normal metrics for the cook fixtures. */
final class CookMetrics {
  private static final ValueLayout.OfLong LE64 = ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final ValueLayout.OfInt LE32 = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  static double scalar(Image ref, Image decoded, MemorySegment blocks) {
    int channels = decoded.format().channels();
    long error = 0;
    for (int y = 0; y < ref.height(); y++) {
      for (int x = 0; x < ref.width(); x++) {
        long block = (long) (y / 4) * Math.ceilDiv(ref.width(), 4) + x / 4;
        int texel = (y % 4) * 4 + x % 4;
        for (int c = 0; c < channels; c++) {
          long word = blocks.get(LE64, (block * channels + c) * 8);
          int a = (int) word & 255, b = (int) (word >>> 8) & 255;
          int i = (int) (word >>> (16 + 3 * texel)) & 7;
          int d = a > b ? 7 : 5;
          int value = switch (i) {
            case 0 -> 35 * a;
            case 1 -> 35 * b;
            default -> i > d ? (i == 7 ? 35 * 255 : 0) : (35 / d) * ((d - i + 1) * a + (i - 1) * b);
          };
          assertEquals((value + 17) / 35, sample(decoded, x, y, c));
          int delta = 35 * sample(ref, x, y, c) - value;
          error += (long) delta * delta;
        }
      }
    }
    return 10 * StrictMath.log10(65025.0 * 1225 * ref.width() * ref.height() * channels / error);
  }

  static double[] angles(Image working, Image decoded) {
    var values = new double[working.width() * working.height()];
    double sum = 0;
    for (int i = 0; i < values.length; i++) {
      int x = i % working.width(), y = i / working.width();
      double nx = component(working, i, 0), ny = component(working, i, 1), nz = component(working, i, 2);
      double dx = 2 * sample(decoded, x, y, 0) / 255.0 - 1;
      double dy = 2 * sample(decoded, x, y, 1) / 255.0 - 1;
      double dz = StrictMath.sqrt(Math.max(0, 1 - dx * dx - dy * dy));
      double norm = StrictMath.sqrt((nx * nx + ny * ny + nz * nz) * (dx * dx + dy * dy + dz * dz));
      values[i] = StrictMath.toDegrees(StrictMath.acos(Math.clamp((nx * dx + ny * dy + nz * dz) / norm, -1, 1)));
      sum += values[i];
    }
    Arrays.sort(values);
    return new double[] {sum / values.length, values[(int) Math.ceil(.99 * values.length) - 1], values[values.length - 1]};
  }

  private static int sample(Image image, int x, int y, int c) {
    return image.pixels().get(ValueLayout.JAVA_BYTE, y * image.rowStride() + (long) x * image.format().channels() + c) & 255;
  }

  private static double component(Image image, int pixel, int c) {
    return image.pixels().get(LE32, 16L * pixel + c * 4) * 0x1.0p-23 - 1;
  }
}
