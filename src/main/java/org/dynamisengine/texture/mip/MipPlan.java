package org.dynamisengine.texture.mip;

import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.internal.color.Transfer;

/** Immutable CPU reference contract for M17's GPU-2 mip generator. All tables are host-built.
 *
 * @param format source layout
 * @param colorSpace source transfer function
 * @param settings source interpretation, filter and execution policy
 * @param threshold minimum passing UNORM16 alpha, or −1 when coverage correction is disabled
 * @param levels ordered output sizes and tap rows
 */
public record MipPlan(PixelFormat format, ColorSpace colorSpace, MipSettings settings,
    int threshold, List<Level> levels) {
  /** Fixed-point weight of a constant-preserving row. */
  public static final int WEIGHT_ONE = 16384;
  /** Fixed-point weight of a constant-preserving alpha-weighted row (Q24). */
  public static final int WEIGHTED_ONE = 1 << 24;
  /** Largest squared normal length that maps to the positive-Z fallback. */
  public static final int NORMAL_FALLBACK_SQUARED = 3;
  /** Number of fractional bits in the coverage scale. */
  public static final int COVERAGE_BITS = 22;

  static final int[] FROM_8 = eotf(255);
  static final int[] FROM_16 = eotf(65535);
  static final int[] TO_8 = thresholds();

  /** Snapshots the ordered levels. */
  public MipPlan {
    Objects.requireNonNull(format);
    Objects.requireNonNull(colorSpace);
    Objects.requireNonNull(settings);
    levels = List.copyOf(levels);
    if (levels.isEmpty() || format.isSigned() || threshold < -1 || threshold > 65535) {
      throw new IllegalArgumentException("invalid mip plan");
    }
  }

  /** Output size and axis rows mapping that output to the previous level.
   * The base level has no filter rows.
   *
   * @param width output columns
   * @param height output rows
   * @param horizontal tap rows indexed by output column
   * @param vertical tap rows indexed by output row
   */
  public record Level(int width, int height, List<Taps> horizontal, List<Taps> vertical) {
    /** Snapshots both axes. */
    public Level {
      horizontal = List.copyOf(horizontal);
      vertical = List.copyOf(vertical);
    }
  }

  /** Weights and mapped coordinates of one output sample, in accumulation order. */
  public static final class Taps {
    final int[] indices;
    final int[] weights;
    final int[] weighted;

    private Taps(AxisWeights raw) {
      indices = raw.indices();
      weights = quantize(raw.weights(), WEIGHT_ONE);
      weighted = quantize(raw.weights(), WEIGHTED_ONE);
    }

    private static int[] quantize(double[] raw, int scale) {
      int[] weights = new int[raw.length];
      double[] residuals = new double[raw.length];
      int remaining = scale;
      for (int i = 0; i < weights.length; i++) {
        double exact = raw[i] * scale;
        weights[i] = (int) StrictMath.floor(exact + 0.5);
        remaining -= weights[i];
        residuals[i] = exact - weights[i];
      }
      int step = Integer.signum(remaining);
      while (remaining != 0) {
        int best = 0;
        for (int i = 1; i < weights.length; i++) {
          if (step * residuals[i] > step * residuals[best]) {
            best = i;
          }
        }
        weights[best] += step;
        residuals[best] = step > 0 ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        remaining -= step;
      }
      int negativeMass = 0;
      for (int weight : weights) {
        negativeMass -= Math.min(0, weight);
      }
      if (negativeMass > scale / 4) {
        throw new IllegalArgumentException("excess negative weight mass: " + negativeMass);
      }
      return weights;
    }

    /** Exposes the signed Q24 weights for premultiplied colour and its divisor.
     *
     * @return read-only table in native integer order
     */
    public MemorySegment weightedWeights() {
      return MemorySegment.ofArray(weighted).asReadOnly();
    }

    /** Exposes the mapped source coordinates as read-only native-order int32 values.
     *
     * @return read-only table in native integer order
     */
    public MemorySegment indices() {
      return MemorySegment.ofArray(indices).asReadOnly();
    }

    /** Exposes the signed Q14 weights as read-only native-order int32 values.
     *
     * @return read-only table in native integer order
     */
    public MemorySegment weights() {
      return MemorySegment.ofArray(weights).asReadOnly();
    }
  }

  /** Exposes the read-only int32 sRGB8 to linear UNORM16 conversion table.
   *
   * @return read-only table in native integer order
   */
  public MemorySegment srgb8ToLinear() {
    return MemorySegment.ofArray(FROM_8).asReadOnly();
  }

  /** Exposes the read-only int32 sRGB16 to linear UNORM16 conversion table.
   *
   * @return read-only table in native integer order
   */
  public MemorySegment srgb16ToLinear() {
    return MemorySegment.ofArray(FROM_16).asReadOnly();
  }

  /** Exposes the read-only int32 thresholds for encoding linear UNORM16 to sRGB8.
   *
   * @return read-only table in native integer order
   */
  public MemorySegment srgb8Thresholds() {
    return MemorySegment.ofArray(TO_8).asReadOnly();
  }

  static MipPlan build(int w, int h, PixelFormat format, ColorSpace space, MipSettings settings) {
    if (w < 1 || h < 1 || format.isSigned()) {
      throw new IllegalArgumentException("invalid mip dimensions or source format: " + format);
    }
    var levels = new ArrayList<Level>();
    levels.add(new Level(w, h, List.of(), List.of()));
    while (w > 1 || h > 1) {
      int dw = Math.max(1, w / 2);
      int dh = Math.max(1, h / 2);
      levels.add(new Level(dw, dh, axis(w, dw, settings), axis(h, dh, settings)));
      w = dw;
      h = dh;
    }
    int threshold = settings.alphaCoverageThreshold().isEmpty() ? -1
        : (int) StrictMath.ceil(settings.alphaCoverageThreshold().getAsDouble() * 65535);
    return new MipPlan(format, space, settings, threshold, levels);
  }

  private static List<Taps> axis(int source, int dest, MipSettings settings) {
    var result = new ArrayList<Taps>(dest);
    for (AxisWeights raw : AxisWeights.build(source, dest, settings)) {
      result.add(new Taps(raw));
    }
    return result;
  }

  private static int[] eotf(int max) {
    int[] table = new int[max + 1];
    for (int i = 0; i <= max; i++) {
      table[i] = (int) StrictMath.floor(Transfer.srgbToLinear((double) i / max) * 65535 + 0.5);
    }
    return table;
  }

  private static int[] thresholds() {
    int[] table = new int[255];
    int next = 1;
    for (int i = 0; i <= 65535 && next <= 255; i++) {
      if (Transfer.linearToSrgb8(i / 65535.0) == next) {
        table[next++ - 1] = i;
      }
    }
    return table;
  }
}
