package org.dynamisengine.texture.cook;

import java.util.Objects;
import org.dynamisengine.texture.bc.BlockFormat;
import org.dynamisengine.texture.bc.BlockQuality;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.mip.MipSettings;

/** Byte-affecting cook settings and a separately selectable worker budget.
 *
 * @param usage interpretation of the source channels
 * @param format output representation
 * @param quality compression search budget
 * @param filter mip resampling kernel
 * @param edgeMode sampling outside each dimension
 * @param alphaThreshold cut-out coverage threshold in [0, 1]
 * @param mipmaps generate the full mip chain
 * @param parallelism maximum workers
 */
public record CookSettings(Usage usage, Format format, BlockQuality quality,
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
    /** Select storage from usage and decoded channel count. */
    AUTO(null, null),
    /** RGB or punch-through RGBA colour. */
    BC1(BlockFormat.BC1, PixelFormat.RGBA8_UNORM),
    /** Colour with explicit four-bit alpha. */
    BC2(BlockFormat.BC2, PixelFormat.RGBA8_UNORM),
    /** Colour with interpolated alpha. */
    BC3(BlockFormat.BC3, PixelFormat.RGBA8_UNORM),
    /** Unsigned linear red. */
    BC4(BlockFormat.BC4, PixelFormat.R8_UNORM),
    /** Signed linear red. */
    BC4_SNORM(BlockFormat.BC4, PixelFormat.R8_SNORM),
    /** Unsigned linear red and green. */
    BC5(BlockFormat.BC5, PixelFormat.RG8_UNORM),
    /** Signed linear red and green. */
    BC5_SNORM(BlockFormat.BC5, PixelFormat.RG8_SNORM),
    /** Block-compressed colour with the source's transfer. */
    BC7(BlockFormat.BC7, PixelFormat.RGBA8_UNORM),
    /** Four uncompressed eight-bit components. */
    RGBA8(null, PixelFormat.RGBA8_UNORM);

    final BlockFormat block;
    final PixelFormat pixels;

    Format(BlockFormat block, PixelFormat pixels) {
      this.block = block;
      this.pixels = pixels;
    }
  }

  /** Validates the material, filter and execution settings. */
  public CookSettings {
    Objects.requireNonNull(usage);
    Objects.requireNonNull(format);
    if ((format.block == BlockFormat.BC4 || format.block == BlockFormat.BC5)
        && usage != Usage.NORMAL && usage != Usage.DATA) {
      throw new IllegalArgumentException(format + " requires NORMAL or DATA usage");
    }
    Objects.requireNonNull(quality);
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
   * @return balanced AUTO settings with clamped edges and threshold 0.5
   */
  public static CookSettings defaults(Usage usage) {
    return new CookSettings(usage, Format.AUTO, BlockQuality.BALANCED,
        MipSettings.Filter.BOX, MipSettings.EdgeMode.CLAMP, 0.5, true,
        Runtime.getRuntime().availableProcessors());
  }

  /** Identifies every byte-affecting setting with locale-independent spellings.
   *
   * @return stable settings identity for a cook cache
   */
  public String identity() {
    return "usage=" + usage.name() + "/format=" + format.name() + "/quality=" + quality.name()
        + "/filter=" + filter.name() + "/edge=" + edgeMode.name() + "/threshold="
        + Double.toHexString(alphaThreshold) + "/mipmaps=" + mipmaps;
  }

  Format resolve(PixelFormat source) {
    if (format != Format.AUTO) {
      return format;
    }
    return switch (usage) {
      case COLOR, COLOR_CUTOUT -> Format.BC7;
      case NORMAL -> Format.BC5;
      case DATA -> source.channels() == 1 ? Format.BC4 : Format.BC7;
    };
  }

  boolean dataChannels() {
    return usage == Usage.NORMAL || usage == Usage.DATA;
  }
}
