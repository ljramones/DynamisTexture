package org.dynamisengine.texture.mip.oracle;

import org.dynamisengine.texture.mip.MipSettings;

/** One table per axis, with source indices and normalized weights in ascending tap order. */
record AxisWeights(int[] indices, double[] weights) {
  static AxisWeights[] build(int source, int dest, MipSettings settings) {
    var table = new AxisWeights[dest];
    for (int i = 0; i < dest; i++) {
      table[i] = settings.filter() == MipSettings.Filter.BOX || source == dest
          ? box(source, dest, i) : kaiser(source, dest, i, settings.edgeMode());
    }
    return table;
  }

  private static AxisWeights box(int source, int dest, int position) {
    long left = (long) position * source;
    long right = left + source;
    int first = (int) (left / dest);
    int count = (int) ((right - 1) / dest - first + 1);
    var taps = new AxisWeights(new int[count], new double[count]);
    for (int j = 0; j < count; j++) {
      int index = first + j;
      long overlap = Math.min(right, (index + 1L) * dest) - Math.max(left, (long) index * dest);
      taps.indices[j] = index;
      taps.weights[j] = (double) overlap / source;
    }
    return taps;
  }

  private static AxisWeights kaiser(int source, int dest, int pos, MipSettings.EdgeMode edge) {
    double scale = (double) source / dest;
    // Separate the integer and fractional centre so translated kernels are bit-identical.
    long numerator = (2L * pos + 1) * source - dest;
    long denominator = 2L * dest;
    long origin = numerator / denominator;
    double fraction = (double) (numerator % denominator) / denominator;
    int first = (int) StrictMath.ceil(fraction - 3 * scale);
    int last = (int) StrictMath.floor(fraction + 3 * scale);
    int count = last - first + 1;
    var taps = new AxisWeights(new int[count], new double[count]);
    double sum = 0;
    for (int j = 0; j < count; j++) {
      double u = (first + j - fraction) / scale;
      double angle = StrictMath.PI * u;
      double sinc = u == 0 ? 1 : StrictMath.sin(angle) / angle;
      double weight = sinc * bessel(4 * StrictMath.sqrt(Math.max(0, 1 - u * u / 9)));
      taps.indices[j] = index(origin + first + j, source, edge);
      taps.weights[j] = weight;
      sum += weight;
    }
    // The common divisor I0(4) cancels during normalization.
    for (int j = 0; j < count; j++) {
      taps.weights[j] /= sum;
    }
    return taps;
  }

  private static int index(long index, int size, MipSettings.EdgeMode edge) {
    return switch (edge) {
      case CLAMP -> (int) Math.clamp(index, 0L, size - 1L);
      case WRAP -> Math.floorMod(index, size);
      case MIRROR -> {
        long period = 2L * size;
        long at = Math.floorMod(index, period);
        yield (int) Math.min(at, period - 1 - at);
      }
    };
  }

  private static double bessel(double x) {
    double sum = 1;
    double term = 1;
    for (int k = 1; k <= 24; k++) {
      term *= x * x / (4.0 * k * k);
      sum += term;
    }
    return sum;
  }
}
