package org.dynamisengine.texture.bc;

/** Format-specific search budget. See {@code docs/bc-encoders.md} for each encoder's search. */
public enum BlockQuality {
  /** Uses the smallest search budget. */
  FAST,
  /** Spends additional search effort to improve reconstruction quality. */
  BALANCED,
  /** Uses the most thorough search available for the format. */
  BEST
}
