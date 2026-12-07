import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.Locale;
import org.dynamisengine.texture.image.Image;

/** Exposure-averaged display PSNR and log-radiance RMSE over three binary16 channels. */
record HdrMetrics(double mpsnr, double logRmse) {
  private static final int EXPOSURES = 21;
  private static final byte[] DISPLAY = new byte[0x8000 * EXPOSURES];
  private static final double[] LOG = new double[0x8000];
  private static final ValueLayout.OfShort HALF = ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  static {
    for (int i = 0; i <= 0x7c00; i++) {
      double v = Float.float16ToFloat((short) i);
      LOG[i] = StrictMath.log(Math.max(v, 0x1p-14)) / StrictMath.log(2);
      for (int e = 0; e < EXPOSURES; e++) {
        double mapped = 255 * StrictMath.pow(Math.scalb(v, e - 10), 1 / 2.2);
        DISPLAY[i * EXPOSURES + e] = (byte) Math.min(255, Math.round(mapped));
      }
    }
  }

  static HdrMetrics score(Image source, Image decoded) {
    if (source.width() != decoded.width() || source.height() != decoded.height()) {
      throw new IllegalArgumentException("different extents");
    }
    long sse = 0;
    double logError = 0;
    for (int y = 0; y < source.height(); y++) {
      for (int x = 0; x < source.width(); x++) {
        for (int c = 0; c < 3; c++) {
          int a = Math.max(0, source.pixels().get(HALF, source.rowStride() * y + 8L*x + 2*c));
          int b = Math.max(0, decoded.pixels().get(HALF, decoded.rowStride() * y + 8L*x + 2*c));
          if (a == b) continue;
          double delta = LOG[a] - LOG[b];
          logError += delta * delta;
          int ai = a * EXPOSURES, bi = b * EXPOSURES;
          for (int e = 0; e < EXPOSURES; e++) {
            int diff = (DISPLAY[ai + e] & 255) - (DISPLAY[bi + e] & 255);
            sse += diff * diff;
          }
        }
      }
    }
    long channels = 3L * source.width() * source.height();
    return new HdrMetrics(10 * Math.log10(65025.0 * channels * EXPOSURES / sse),
        Math.sqrt(logError / channels));
  }

  @Override public String toString() { return String.format(Locale.ROOT, "%.9f,%.9f", mpsnr, logRmse); }
}
