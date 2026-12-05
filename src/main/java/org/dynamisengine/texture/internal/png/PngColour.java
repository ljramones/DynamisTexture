package org.dynamisengine.texture.internal.png;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import org.dynamisengine.texture.decode.ImageMetadata;
import org.dynamisengine.texture.decode.ImageMetadata.Source;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.TextureFormatException;

final class PngColour {
  private static final int CICP = 0x63494350, ICC = 0x69434350, SRGB = 0x73524742;
  private static final int GAMA = 0x67414d41, CHRM = 0x6348524d;
  // cHRM stores xy coordinates as unsigned integers in units of 1/100000.
  private static final int[] BT709 = {31270, 32900, 64000, 33000, 30000, 60000, 15000, 6000};
  private final PngDecoder png;
  private ByteBuffer cicp;
  private ByteBuffer icc;
  private String description;
  private boolean srgb;
  private Source declaredSource = Source.UNTAGGED;
  private boolean invalidContent;
  private long gammaCode;
  private final Set<Integer> seen = new HashSet<>();
  private boolean standardChrm = true;
  private long iccOffset;

  private record Metadata(Optional<ColorSpace> declaredColorSpace, Source declaredSource,
                          Source source, OptionalDouble gamma, Optional<String> iccDescription)
      implements ImageMetadata {}

  PngColour(PngDecoder png) {
    this.png = png;
  }

  boolean recognizes(int type) {
    return type == CICP || type == ICC || type == SRGB || type == GAMA || type == CHRM;
  }

  void accept(int type, ByteBuffer b) throws TextureFormatException {
    if (!seen.add(type)) {
      return;
    }
    Source source = switch (type) {
      case CICP -> Source.CICP;
      case ICC -> Source.ICC;
      case SRGB -> Source.SRGB_CHUNK;
      case GAMA -> Source.GAMMA;
      default -> Source.UNTAGGED;
    };
    if (source.ordinal() < declaredSource.ordinal()) {
      declaredSource = source;
    }
    try {
      parse(type, b);
    } catch (TextureFormatException e) {
      contentFailure(e);
    }
  }

  private void contentFailure(TextureFormatException e) throws TextureFormatException {
    if (png.options.colorSpaceOverride().isEmpty()
        || e.reason() != TextureFormatException.Reason.MALFORMED) {
      throw e;
    }
    invalidContent = true;
  }

  private void parse(int type, ByteBuffer b) throws TextureFormatException {
    int n = b.remaining();
    switch (type) {
      case CICP -> {
        if (n != 4) {
          throw png.bad("invalid cICP");
        }
        cicp = b;
      }
      case ICC -> {
        int end = 0;
        while (end < Math.min(n, 80) && b.get(end) != 0) {
          end++;
        }
        if (end == 0 || end >= 80 || end + 2 >= n || b.get(end + 1) != 0) {
          throw png.bad("invalid iCCP name or compression");
        }
        description = StandardCharsets.ISO_8859_1.decode(b.slice(0, end)).toString();
        icc = b.slice(end + 2, n - end - 2);
        iccOffset = png.offset;
      }
      case SRGB -> {
        if (n != 1 || (b.get(0) & 255) > 3) {
          throw png.bad("invalid sRGB");
        }
        srgb = true;
      }
      case GAMA -> {
        if (n != 4 || b.getInt(0) == 0) {
          throw png.bad("invalid gAMA");
        }
        gammaCode = Integer.toUnsignedLong(b.getInt(0));
      }
      case CHRM -> {
        if (n != 32) {
          throw png.bad("invalid cHRM");
        }
        for (int i = 0; i < BT709.length; i++) {
          long xy = Integer.toUnsignedLong(b.getInt(4 * i));
          if (Math.abs(xy - BT709[i]) > 1000) {
            standardChrm = false;
          }
        }
      }
      default -> throw new AssertionError(type);
    }
  }

  ImageMetadata resolve() throws TextureFormatException {
    boolean override = png.options.colorSpaceOverride().isPresent();
    ColorSpace declared = null;
    if (icc != null) {
      png.offset = iccOffset;
      try {
        IccProfile profile = IccProfile.read(png, icc);
        description = profile.description().orElse(description);
        if (declaredSource == Source.ICC) {
          declared = profile.classify();
        }
      } catch (TextureFormatException e) {
        description = null;
        contentFailure(e);
      }
    }
    if (cicp != null) {
      if (cicp.get(0) == 1 && cicp.get(2) == 0 && cicp.get(3) == 1) {
        declared = switch (cicp.get(1)) {
          case 13 -> ColorSpace.SRGB;
          case 8 -> ColorSpace.LINEAR;
          default -> null;
        };
      }
    } else if (declaredSource == Source.SRGB_CHUNK && srgb) {
      declared = ColorSpace.SRGB;
    } else if (declaredSource == Source.GAMMA && gammaCode != 0) {
      if (standardChrm) {
        if (gammaCode == 100000) {
          declared = ColorSpace.LINEAR;
        } else if (Math.abs(100000.0 / gammaCode - 2.2) <= 0.05) {
          declared = ColorSpace.SRGB;
        }
      }
    } else if (declaredSource == Source.UNTAGGED) {
      if (standardChrm) {
        declared = ColorSpace.SRGB;
      }
    }
    return new Metadata(Optional.ofNullable(invalidContent ? null : declared), declaredSource,
        override ? Source.OVERRIDE : declaredSource,
        gammaCode == 0 ? OptionalDouble.empty() : OptionalDouble.of(gammaCode / 100000.0),
        Optional.ofNullable(description));
  }
}
