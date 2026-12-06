package org.dynamisengine.texture.bc;

/** Treatment of alpha during block compression. */
public enum AlphaPolicy {
  /** Score and preserve alpha according to the selected block format. */
  PRESERVE,
  /** Treat the texture as opaque. BC7 may reconstruct alpha as 254 or 255. */
  NONE
}
