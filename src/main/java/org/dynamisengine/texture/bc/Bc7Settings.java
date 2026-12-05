package org.dynamisengine.texture.bc;

import java.util.Objects;

/** Search and execution policy for one BC7 level.
 *
 * @param quality partition search and endpoint refinement budget
 * @param parallelism maximum worker count
 */
public record Bc7Settings(Quality quality, int parallelism) {
  /** All levels consider the eight modes, rotations, and legal index selections. */
  public enum Quality {
    /** Fit one ranked partition per mode with one endpoint estimate. */
    FAST(1, 1),
    /** Fit three ranked partitions per mode with one least-squares refinement. */
    BALANCED(3, 2),
    /** Fit eight ranked partitions per mode with up to three least-squares refinements. */
    BEST(8, 4);

    final int partitions;
    final int iterations;

    Quality(int partitions, int iterations) {
      this.partitions = partitions;
      this.iterations = iterations;
    }
  }

  /** Checks the search level and worker count. */
  public Bc7Settings {
    Objects.requireNonNull(quality);
    if (parallelism < 1) {
      throw new IllegalArgumentException("parallelism must be positive");
    }
  }

  /** Selects balanced search and one worker per available processor.
   *
   * @return default encoding policy
   */
  public static Bc7Settings defaults() {
    return new Bc7Settings(Quality.BALANCED, Runtime.getRuntime().availableProcessors());
  }
}
