package org.dynamisengine.texture.decode;

import java.util.Optional;
import java.util.OptionalDouble;
import org.dynamisengine.texture.image.ColorSpace;

/** Colour declarations retained separately from an optional caller override. */
public interface ImageMetadata {
  /** {@return recognized source space, empty for unclassified declarations}
   * An overridden ICC declaration is classified only if this accessor is called.
   */
  Optional<ColorSpace> declaredColorSpace();

  /** {@return highest-priority declaration in the file} */
  Source declaredSource();

  /** {@return basis of the effective pixel interpretation} */
  Source source();

  /** {@return declared PNG image gamma, when present} */
  OptionalDouble gamma();

  /** {@return embedded ICC description, or the PNG profile name when unavailable} */
  Optional<String> iccDescription();

  /** Origin of a colour-space interpretation. */
  enum Source {
    /** Coding-independent code points. */
    CICP,
    /** Embedded ICC profile. */
    ICC,
    /** Explicit standard RGB chunk. */
    SRGB_CHUNK,
    /** Image gamma with optional chromaticities. */
    GAMMA,
    /** Default for an untagged image. */
    UNTAGGED,
    /** Caller-supplied transfer function. */
    OVERRIDE
  }
}
