package org.dynamisengine.texture.mip.oracle;

import org.dynamisengine.texture.mip.MipSettings;
import org.dynamisengine.texture.mip.MipChain;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SegmentAllocator;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;

/** Builds mip levels in linear light using separable spatial filtering. */
public final class MipGenerator {
  static final ValueLayout.OfFloat FLOAT =
      ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  private MipGenerator() {}

  /** Builds levels with automatic storage lifetime.
   *
   * @param image source image
   * @param settings filter and material policy
   * @return levels in descending resolution
   */
  public static MipChain generate(Image image, MipSettings settings) {
    return generate(image, settings, Arena.ofAuto());
  }

  /** Builds a full chain, allocating every returned level on the calling thread.
   *
   * @param image source image
   * @param settings filter and material policy
   * @param allocator storage for all returned levels
   * @return linear RGBA float levels with straight alpha
   */
  public static MipChain generate(Image image, MipSettings settings, SegmentAllocator allocator) {
    return generate(image, settings, allocator, null);
  }

  /** Oracle observations before output clamping or coverage correction. */
  public record Footprint(double[] alpha, double[] kappa, double[] length, double[] normalKappa) {}

  /** Captures signed vertical alpha and the conditioning of the real 2D footprint. */
  public static MipChain generate(Image image, MipSettings settings, SegmentAllocator allocator,
      java.util.List<Footprint> filteredAlpha) {
    return generate(image, settings, allocator, filteredAlpha, null);
  }

  /** Also retains the unscaled oracle inputs used by the next filtering pass. */
  public static MipChain generate(Image image, MipSettings settings, SegmentAllocator allocator,
      java.util.List<Footprint> filteredAlpha, java.util.List<Image> rawLevels) {
    int workers = Math.min(settings.parallelism(), Runtime.getRuntime().availableProcessors());
    try (Arena shared = Arena.ofShared();
        ForkJoinPool pool = workers > 1 ? new ForkJoinPool(workers) : null) {
      var levels = new ArrayList<Image>();
      int w = image.width();
      int h = image.height();
      Image base = baseLevel(image, settings, allocator);
      levels.add(base);
      if (rawLevels != null) rawLevels.add(base);
      MemorySegment previous = base.pixels();
      if (pool != null && (w > 1 || h > 1)) {
        // Workers must also support sources/destinations owned by a confined caller arena.
        previous = shared.allocate(base.pixels().byteSize(), 4);
        previous.copyFrom(base.pixels());
      }
      boolean weighted = settings.alphaWeighted() && image.format().hasAlpha()
          && !settings.normalMap();
      double threshold = settings.alphaCoverageThreshold().orElse(0);
      double target = settings.alphaCoverageThreshold().isPresent()
          ? coverage(previous, threshold, 1) : 0;
      while (w > 1 || h > 1) {
        int dw = Math.max(1, w / 2);
        int dh = Math.max(1, h / 2);
        var raw = shared.allocate((long) dw * dh * 16, 4);
        int count = Math.multiplyExact(dw, dh);
        var sums = filteredAlpha == null ? null : new Footprint(new double[count], new double[count],
            settings.normalMap() ? new double[count] : null, settings.normalMap() ? new double[count] : null);
        if (filteredAlpha != null) {
          filteredAlpha.add(sums);
        }
        downsample(previous, w, h, raw, dw, dh, weighted, !image.format().isFloat(),
            settings, pool, sums);
        var output = allocator.allocate(raw.byteSize(), 4);
        output.copyFrom(raw);
        if (rawLevels != null) {
          var snapshot = output;
          if (settings.alphaCoverageThreshold().isPresent()) {
            snapshot = allocator.allocate(raw.byteSize(), 4);
            snapshot.copyFrom(raw);
          }
          rawLevels.add(level(dw, dh, snapshot));
        }
        if (settings.alphaCoverageThreshold().isPresent()) {
          preserveCoverage(output, threshold, target);
        }
        levels.add(level(dw, dh, output));
        previous = raw;
        w = dw;
        h = dh;
      }
      return new MipChain(levels, allocator);
    }
  }

  /** Converts level zero to working pixels, applying the same normal-map policy as a full chain.
   *
   * @param image source image
   * @param settings material policy
   * @param allocator storage for the result
   * @return full-resolution linear RGBA float level
   */
  public static Image baseLevel(Image image, MipSettings settings, SegmentAllocator allocator) {
    if (!settings.normalMap()) {
      return Images.toWorking(image, allocator);
    }
    try (Arena scratch = Arena.ofConfined()) {
      Image vectors = Images.toWorking(image.withColorSpace(ColorSpace.LINEAR), scratch);
      var pixels = allocator.allocate(vectors.pixels().byteSize(), 4);
      pixels.copyFrom(vectors.pixels());
      for (long at = 0; at < pixels.byteSize(); at += 16) {
        normalize(pixels, at);
      }
      return level(image.width(), image.height(), pixels);
    }
  }

  private static Image level(int width, int height, MemorySegment pixels) {
    return new Image(width, height, PixelFormat.RGBA32_SFLOAT, ColorSpace.LINEAR,
        width * 16L, pixels);
  }

  private static void downsample(MemorySegment source, int sw, int sh, MemorySegment dest,
      int dw, int dh, boolean weighted, boolean ldr, MipSettings settings, ForkJoinPool pool,
      Footprint observation) {
    var xs = AxisWeights.build(sw, dw, settings);
    var ys = AxisWeights.build(sh, dh, settings);
    int channels = weighted ? 7 : 4;
    try (Arena scratch = Arena.ofShared()) {
      var horizontal = scratch.allocate((long) dw * sh * channels * 4, 4);
      var mass = observation != null && weighted
          ? scratch.allocate((long) dw * sh * 16, 8) : null;
      var normals = observation != null && settings.normalMap()
          ? scratch.allocate((long) dw * sh * 32, 8) : null;
      rows(sh, pool, y -> {
        double[] sum = new double[channels];
        double[] vector = new double[4];
        for (int x = 0; x < dw; x++) {
          Arrays.fill(sum, 0);
          double absolute = 0;
          Arrays.fill(vector, 0);
          AxisWeights taps = xs[x];
          for (int j = 0; j < taps.indices().length; j++) {
            long at = ((long) y * sw + taps.indices()[j]) * 16;
            double weight = taps.weights()[j];
            double alpha = source.get(FLOAT, at + 12);
            sum[3] += weight * alpha;
            if (mass != null) absolute += Math.abs(weight) * alpha;
            if (normals != null) {
              double x0 = 2.0 * source.get(FLOAT, at) - 1;
              double y0 = 2.0 * source.get(FLOAT, at + 4) - 1;
              double z0 = 2.0 * source.get(FLOAT, at + 8) - 1;
              vector[0] += weight * x0;
              vector[1] += weight * y0;
              vector[2] += weight * z0;
              vector[3] += Math.abs(weight) * norm(x0, y0, z0);
            }
            for (int c = 0; c < 3; c++) {
              double colour = source.get(FLOAT, at + 4 * c);
              sum[c] += weight * colour;
              if (weighted) {
                sum[4 + c] += weight * (colour * alpha);
              }
            }
          }
          if (normals != null) {
            long index = ((long) y * dw + x) * 4;
            for (int c = 0; c < 4; c++) normals.setAtIndex(ValueLayout.JAVA_DOUBLE, index + c, vector[c]);
          }
          if (mass != null) {
            long at = ((long) y * dw + x) * 16;
            mass.set(ValueLayout.JAVA_DOUBLE, at, sum[3]);
            mass.set(ValueLayout.JAVA_DOUBLE, at + 8, absolute);
          }
          long index = ((long) y * dw + x) * channels;
          for (int c = 0; c < channels; c++) {
            horizontal.setAtIndex(FLOAT, index + c, (float) sum[c]);
          }
        }
      });
      rows(dh, pool, y -> {
        double[] sum = new double[channels];
        double[] vector = new double[4];
        AxisWeights taps = ys[y];
        for (int x = 0; x < dw; x++) {
          Arrays.fill(sum, 0);
          double signed = 0, absolute = 0;
          Arrays.fill(vector, 0);
          for (int j = 0; j < taps.indices().length; j++) {
            if (normals != null) {
              long index = ((long) taps.indices()[j] * dw + x) * 4;
              for (int c = 0; c < 4; c++) {
                double w = c == 3 ? Math.abs(taps.weights()[j]) : taps.weights()[j];
                vector[c] += w * normals.getAtIndex(ValueLayout.JAVA_DOUBLE, index + c);
              }
            }
            if (mass != null) {
              long at = ((long) taps.indices()[j] * dw + x) * 16;
              signed += taps.weights()[j] * mass.get(ValueLayout.JAVA_DOUBLE, at);
              absolute += Math.abs(taps.weights()[j]) * mass.get(ValueLayout.JAVA_DOUBLE, at + 8);
            }
            long index = ((long) taps.indices()[j] * dw + x) * channels;
            for (int c = 0; c < channels; c++) {
              sum[c] += taps.weights()[j] * horizontal.getAtIndex(FLOAT, index + c);
            }
          }
          if (observation != null) {
            int pixel = y * dw + x;
            observation.alpha()[pixel] = sum[3];
            observation.kappa()[pixel] = absolute == 0 ? 0 : absolute / Math.abs(signed);
          }
          long at = ((long) y * dw + x) * 16;
          for (int c = 0; c < 4; c++) {
            double v = weighted && c < 3 && sum[3] != 0 ? sum[4 + c] / sum[3] : sum[c];
            dest.set(FLOAT, at + 4 * c, (float) (ldr ? Math.clamp(v, 0, 1) : v));
          }
          if (settings.normalMap()) {
            if (normals != null) {
              int pixel = y * dw + x;
              observation.length()[pixel] = norm(2.0 * dest.get(FLOAT, at) - 1,
                  2.0 * dest.get(FLOAT, at + 4) - 1, 2.0 * dest.get(FLOAT, at + 8) - 1);
              observation.normalKappa()[pixel] = vector[3] == 0 ? 0 : vector[3] / norm(vector[0], vector[1], vector[2]);
            }
            normalize(dest, at);
          }
        }
      });
    }
  }

  private static double norm(double x, double y, double z) {
    return StrictMath.sqrt(x*x + y*y + z*z);
  }

  private static void rows(int count, ForkJoinPool pool, IntConsumer row) {
    if (pool == null || count < 8) {
      IntStream.range(0, count).forEach(row);
    } else {
      pool.submit(() -> IntStream.range(0, count).parallel().forEach(row)).join();
    }
  }

  private static void normalize(MemorySegment pixels, long at) {
    double x = 2.0 * pixels.get(FLOAT, at) - 1;
    double y = 2.0 * pixels.get(FLOAT, at + 4) - 1;
    double z = 2.0 * pixels.get(FLOAT, at + 8) - 1;
    double length = StrictMath.sqrt(x * x + y * y + z * z);
    boolean valid = length >= 1e-12;
    pixels.set(FLOAT, at, (float) ((1 + (valid ? x / length : 0)) * 0.5));
    pixels.set(FLOAT, at + 4, (float) ((1 + (valid ? y / length : 0)) * 0.5));
    pixels.set(FLOAT, at + 8, (float) ((1 + (valid ? z / length : 1)) * 0.5));
  }

  private static double coverage(MemorySegment pixels, double threshold, double scale) {
    long count = 0;
    for (long at = 12; at < pixels.byteSize(); at += 16) {
      if ((float) Math.min(1, pixels.get(FLOAT, at) * scale) >= threshold) {
        count++;
      }
    }
    return (double) count / (pixels.byteSize() / 16);
  }

  private static void preserveCoverage(MemorySegment pixels, double threshold, double target) {
    double lo = 0;
    double hi = 4;
    double best = lo;
    double error = Math.abs(coverage(pixels, threshold, lo) - target);
    // Include both endpoints, then retain the closest of the 24 bisection samples.
    for (int i = 0; i <= 24; i++) {
      double scale = i == 0 ? hi : (lo + hi) / 2;
      double fraction = coverage(pixels, threshold, scale);
      double distance = Math.abs(fraction - target);
      if (distance < error || Double.compare(distance, error) == 0 && scale < best) {
        best = scale;
        error = distance;
      }
      if (i > 0) {
        if (fraction >= target) {
          hi = scale;
        } else {
          lo = scale;
        }
      }
    }
    for (long at = 12; at < pixels.byteSize(); at += 16) {
      pixels.set(FLOAT, at, (float) Math.min(1, pixels.get(FLOAT, at) * best));
    }
  }
}
