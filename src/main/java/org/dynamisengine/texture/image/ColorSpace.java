package org.dynamisengine.texture.image;

/** Transfer function for the colour channels. Alpha always uses linear light. */
public enum ColorSpace {
  /** IEC 61966-2-1 encoded colour. */
  SRGB,
  /** Samples proportional to light intensity. */
  LINEAR
}
