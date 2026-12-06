package org.dynamisengine.texture.bc;

/** Search budget for block compression. BC7 considers all eight modes at every level. */
public enum BlockQuality {
  /** Fit one ranked partition per mode with one endpoint estimate. */
  FAST(1, 1),
  /** Fit three ranked partitions per mode with one least-squares refinement. */
  BALANCED(3, 2),
  /** Fit every legal partition per mode with up to three least-squares refinements. */
  BEST(64, 4);

  final int partitions;
  final int iterations;

  BlockQuality(int partitions, int iterations) {
    this.partitions = partitions;
    this.iterations = iterations;
  }
}
