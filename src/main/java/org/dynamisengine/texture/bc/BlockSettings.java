package org.dynamisengine.texture.bc;

import java.util.Objects;

/** Search and execution policy for one compressed level.
 *
 * @param quality partition search and endpoint refinement budget
 * @param alphaPolicy alpha reconstruction contract
 * @param parallelism maximum worker count
 */
public record BlockSettings(BlockQuality quality, AlphaPolicy alphaPolicy, int parallelism) {
  /** Checks the search level and worker count. */
  public BlockSettings {
    Objects.requireNonNull(quality);
    Objects.requireNonNull(alphaPolicy);
    if (parallelism < 1) {
      throw new IllegalArgumentException("parallelism must be positive");
    }
  }

  /** Selects the alpha-preserving policy for RGBA input.
   *
   * @param quality search budget
   * @param parallelism maximum workers
   */
  public BlockSettings(BlockQuality quality, int parallelism) {
    this(quality, AlphaPolicy.PRESERVE, parallelism);
  }

  /** Selects balanced search and one worker per available processor.
   *
   * @return default encoding policy
   */
  public static BlockSettings defaults() {
    return new BlockSettings(BlockQuality.BALANCED, Runtime.getRuntime().availableProcessors());
  }
}
