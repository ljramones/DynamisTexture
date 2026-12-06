import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Independent wire-level objectives and level-zero normal angles. */
final class TextureMetrics {
  static final ValueLayout.OfLong LE = ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  static long exact(TextureInputs input, MemorySegment blocks) {
    int channels = input.channels();
    int width = CorpusImage.SIZE;
    int[] palette = new int[8];
    long total = 0;
    for (int by = 0; by < width / 4; by++) {
      for (int bx = 0; bx < width / 4; bx++) {
        for (int c = 0; c < channels; c++) {
          long word = blocks.get(LE, ((long) (by * (width / 4) + bx) * channels + c) * 8);
          int rawA = input.signed() ? (byte) word : (int) word & 255;
          int rawB = input.signed() ? (byte) (word >>> 8) : (int) (word >>> 8) & 255;
          int a = Math.max(-127, rawA), b = Math.max(-127, rawB);
          int d = rawA > rawB ? 7 : 5;
          palette[0] = 35 * a;
          palette[1] = 35 * b;
          palette[6] = input.signed() ? -4445 : 0;
          palette[7] = input.signed() ? 4445 : 8925;
          for (int k = 1; k < d; k++) {
            palette[k + 1] = (35 / d) * ((d - k) * a + k * b);
          }
          long indices = word >>> 16;
          for (int i = 0; i < 16; i++, indices >>>= 3) {
            byte sample = input.pixels()[((4 * by + i / 4) * width + 4 * bx + i % 4) * channels + c];
            int value = input.signed() ? Math.max(-127, sample) : sample & 255;
            int delta = 35 * value - palette[(int) indices & 7];
            total += delta * delta;
          }
        }
      }
    }
    return total;
  }

  record Angles(double mean, double p99, double max) {}

  static Angles angles(byte[] source, byte[] decoded, int channels, boolean signed) {
    double[] angles = new double[source.length / 4];
    double sum = 0;
    for (int i = 0; i < angles.length; i++) {
      double x = (source[4 * i] & 255) * (2.0 / 255) - 1;
      double y = (source[4 * i + 1] & 255) * (2.0 / 255) - 1;
      double z = (source[4 * i + 2] & 255) * (2.0 / 255) - 1;
      double length = StrictMath.sqrt(x * x + y * y + z * z);
      double rx = signed ? decoded[channels * i] / 127.0 : (decoded[channels * i] & 255) * (2.0 / 255) - 1;
      double ry = signed ? decoded[channels * i + 1] / 127.0 : (decoded[channels * i + 1] & 255) * (2.0 / 255) - 1;
      double rz = StrictMath.sqrt(Math.max(0, 1 - rx * rx - ry * ry));
      double rl = StrictMath.sqrt(rx * rx + ry * ry + rz * rz);
      double dot = length == 0 ? rz / rl : (rx * x + ry * y + rz * z) / (length * rl);
      double angle = StrictMath.toDegrees(StrictMath.acos(Math.clamp(dot, -1.0, 1.0)));
      angles[i] = angle;
      sum += angle;
    }
    Arrays.sort(angles);
    return new Angles(sum / angles.length, angles[(int) Math.ceil(.99 * angles.length) - 1],
        angles[angles.length - 1]);
  }

  record Scalar(double psnr, double ssim) {}

  static Scalar scalar(TextureInputs input, byte[] decoded) {
    int n = input.channels();
    int range = input.signed() ? 254 : 255;
    long squared = 0;
    byte[] a = new byte[4 * decoded.length / n], b = new byte[a.length];
    for (int i = 0; i < decoded.length; i++) {
      int x = input.signed() ? input.pixels()[i] + 127 : input.pixels()[i] & 255;
      int y = input.signed() ? decoded[i] + 127 : decoded[i] & 255;
      squared += (x - y) * (x - y);
      int offset = 4 * (i / n) + i % n;
      a[offset] = (byte) Math.round(x * 255.0 / range);
      b[offset] = (byte) Math.round(y * 255.0 / range);
    }
    double ssim = 0;
    for (int c = 0; c < n; c++) {
      ssim += Metrics.ssim(a, b, CorpusImage.SIZE, CorpusImage.SIZE, c);
    }
    return new Scalar(10 * StrictMath.log10((double) range * range * decoded.length / squared), ssim / n);
  }
}
