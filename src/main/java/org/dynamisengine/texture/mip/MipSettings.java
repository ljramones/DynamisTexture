package org.dynamisengine.texture.mip;

import java.util.OptionalDouble;

/** Policy for downsampling each axis and handling material channels.
 *
 * @param filter resampling kernel
 * @param edgeMode extension outside the source
 * @param alphaWeighted weight colour by alpha when the source has alpha
 * @param alphaCoverageThreshold optional cut-out threshold in [0, 1]
 * @param normalMap interpret RGB as encoded tangent-space normals
 * @param parallelism maximum number of workers
 */
public record MipSettings(Filter filter, EdgeMode edgeMode, boolean alphaWeighted,
    OptionalDouble alphaCoverageThreshold, boolean normalMap, int parallelism) {
  /** Separable reconstruction kernel. */
  public enum Filter {
    /** Exact source-texel overlap. */
    BOX,
    /** Three-lobe Kaiser-windowed sinc, beta four. */
    KAISER
  }

  /** Sampling convention beyond either edge. */
  public enum EdgeMode {
    /** Repeat the closest texel. */
    CLAMP,
    /** Periodic extension. */
    WRAP,
    /** Mirrored repeat, including both endpoint texels. */
    MIRROR
  }

  /** Checks the filter, threshold and execution settings. */
  public MipSettings {
    if (filter == null) {
      throw new IllegalArgumentException("filter is required");
    }
    if (edgeMode == null) {
      throw new IllegalArgumentException("edgeMode is required");
    }
    if (alphaCoverageThreshold == null || alphaCoverageThreshold.isPresent()
        && !(alphaCoverageThreshold.getAsDouble() >= 0
            && alphaCoverageThreshold.getAsDouble() <= 1)) {
      throw new IllegalArgumentException("alphaCoverageThreshold must be empty or in [0, 1]");
    }
    if (parallelism < 1) {
      throw new IllegalArgumentException("parallelism must be positive");
    }
  }

  /** Creates the default box filter with clamped edges.
   *
   * @return settings for straight-alpha colour textures
   */
  public static MipSettings defaults() {
    return new MipSettings(Filter.BOX, EdgeMode.CLAMP, true, OptionalDouble.empty(), false,
        Runtime.getRuntime().availableProcessors());
  }
}
