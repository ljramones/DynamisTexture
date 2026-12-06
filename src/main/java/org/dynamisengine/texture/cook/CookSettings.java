package org.dynamisengine.texture.cook;

import java.util.Objects;
import org.dynamisengine.texture.bc.Bc7Settings;
import org.dynamisengine.texture.mip.MipSettings;

/** Byte-affecting cook settings and a separately selectable worker budget.
 *
 * @param usage interpretation of the source channels
 * @param format output representation
 * @param bc7Quality compression search budget
 * @param filter mip resampling kernel
 * @param edgeMode sampling outside each dimension
 * @param alphaThreshold cut-out coverage threshold in [0, 1]
 * @param mipmaps generate the full mip chain
 * @param parallelism maximum workers
 */
public record CookSettings(Usage usage, Format format, Bc7Settings.Quality bc7Quality,
    MipSettings.Filter filter, MipSettings.EdgeMode edgeMode, double alphaThreshold,
    boolean mipmaps, int parallelism) {
  /** Source material role. */
  public enum Usage {
    /** Straight-alpha colour in the decoded colour space. */
    COLOR,
    /** Colour with coverage preservation at the alpha threshold. */
    COLOR_CUTOUT,
    /** Tangent-space normals whose vectors are normalized at every level. */
    NORMAL,
    /** Linear data channels with independent filtering. */
    DATA
  }

  /** GPU storage representation. */
  public enum Format {
    /** Block-compressed 8 bits per texel. */
    BC7,
    /** Four uncompressed eight-bit components. */
    RGBA8
  }

  /** Validates the material, filter and execution settings. */
  public CookSettings {
    Objects.requireNonNull(usage);
    Objects.requireNonNull(format);
    Objects.requireNonNull(bc7Quality);
    Objects.requireNonNull(filter);
    Objects.requireNonNull(edgeMode);
    if (!(alphaThreshold >= 0 && alphaThreshold <= 1)) {
      throw new IllegalArgumentException("alphaThreshold must be in [0, 1]");
    }
    if (parallelism < 1) {
      throw new IllegalArgumentException("parallelism must be positive");
    }
  }

  /** Creates a balanced BC7 colour cook with a full box-filtered mip chain.
   *
   * @return default colour settings
   */
  public static CookSettings defaults() {
    return defaults(Usage.COLOR);
  }

  /** Selects the default settings for a material role.
   *
   * @param usage material interpretation
   * @return balanced BC7 settings with clamped edges and threshold 0.5
   */
  public static CookSettings defaults(Usage usage) {
    return new CookSettings(usage, Format.BC7, Bc7Settings.Quality.BALANCED,
        MipSettings.Filter.BOX, MipSettings.EdgeMode.CLAMP, 0.5, true,
        Runtime.getRuntime().availableProcessors());
  }

  /** Identifies every byte-affecting setting with locale-independent spellings.
   *
   * @return stable settings identity for a cook cache
   */
  public String identity() {
    return "usage=" + usage.name() + "/format=" + format.name() + "/quality=" + bc7Quality.name()
        + "/filter=" + filter.name() + "/edge=" + edgeMode.name() + "/threshold="
        + Double.toHexString(alphaThreshold) + "/mipmaps=" + mipmaps;
  }

  boolean dataChannels() {
    return usage == Usage.NORMAL || usage == Usage.DATA;
  }
}
