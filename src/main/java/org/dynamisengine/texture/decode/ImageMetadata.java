package org.dynamisengine.texture.decode;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import org.dynamisengine.texture.image.ColorSpace;

/** Colour declarations retained separately from an optional caller override. */
public interface ImageMetadata {
  /** {@return recognized source space, empty for unclassified declarations}
   * With an override, the decoder interprets the source declaration best-effort.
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

  /** Preserves the original Radiance colour and exposure declarations.
   *
   * @return EXPOSURE, COLORCORR and PRIMARIES header lines in file order
   */
  default List<String> radianceDeclarations() {
    return List.of();
  }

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
    OVERRIDE,
    /** Radiance RGBE linear light. */
    RADIANCE
  }
}
