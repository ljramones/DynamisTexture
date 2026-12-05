package org.dynamisengine.texture.internal.png;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.TextureFormatException;
import org.dynamisengine.texture.internal.color.Transfer;

/** ICC.1 matrix/TRC profiles, with tag offsets relative to the profile header. */
final class IccProfile {
  private static final int[] XYZ = {0x7258595a, 0x6758595a, 0x6258595a};
  private static final int[] TRC = {0x72545243, 0x67545243, 0x62545243};
  private static final double[][] D50 = {
      {0.436075, 0.222505, 0.013932}, {0.385065, 0.716879, 0.097105},
      {0.143080, 0.060617, 0.714173}};
  private final String source;
  private final long offset;
  private final ByteBuffer profile;
  private final int count;

  private IccProfile(PngDecoder png, ByteBuffer profile) throws TextureFormatException {
    this.source = png.source;
    this.offset = png.offset;
    this.profile = profile;
    if (profile.limit() < 132 || profile.getInt(0) != profile.limit()
        || profile.getInt(36) != 0x61637370) {
      throw png.bad("ICC header");
    }
    count = profile.getInt(128);
    if (count < 0 || count > (profile.limit() - 132) / 12) {
      throw png.bad("ICC tag count");
    }
    for (int i = 0; i < count; i++) {
      int index = 132 + 12 * i;
      int offset = profile.getInt(index + 4);
      int size = profile.getInt(index + 8);
      if (offset < 132 + count * 12 || (offset & 3) != 0 || size < 8
          || offset > profile.limit() - size) {
        throw png.bad("ICC tag bounds");
      }
    }
  }

  static IccProfile read(PngDecoder png, ByteBuffer encoded) throws TextureFormatException {
    // Verify the entire stream and configured byte limit before allocating profile storage.
    int size = inflate(png, encoded, null);
    byte[] profile = new byte[size];
    inflate(png, encoded, profile);
    return new IccProfile(png, ByteBuffer.wrap(profile));
  }

  private static int inflate(PngDecoder png, ByteBuffer encoded, byte[] target)
      throws TextureFormatException {
    byte[] scratch = new byte[4096];
    long limit = Math.min(Integer.MAX_VALUE - 8L, png.options.limits().maxMetadataBytes());
    int used = 0;
    try (var inflater = new Inflater()) {
      inflater.setInput(encoded.duplicate());
      while (!inflater.finished()) {
        int n = inflater.inflate(scratch, 0, (int) Math.min(scratch.length, limit - used + 1));
        if ((long) used + n > limit) {
          throw png.limit("inflated ICC metadata");
        }
        if (n == 0 && !inflater.finished()) {
          throw png.bad("incomplete iCCP stream");
        }
        if (target != null) {
          System.arraycopy(scratch, 0, target, used, n);
        }
        used += n;
      }
    } catch (DataFormatException e) {
      throw png.bad("invalid iCCP deflate");
    }
    return used;
  }

  private TextureFormatException bad(String detail) {
    return new TextureFormatException(TextureFormatException.Reason.MALFORMED, source, offset, detail);
  }

  Optional<ColorSpace> classifyOverrideDeclaration() {
    try {
      return Optional.ofNullable(classify());
    } catch (TextureFormatException e) {
      // The caller supplied the interpretation. An unusable declaration has no known space.
      return Optional.empty();
    }
  }

  private ByteBuffer tag(int signature) throws TextureFormatException {
    ByteBuffer found = null;
    for (int i = 0; i < count; i++) {
      int index = 132 + 12 * i;
      if (profile.getInt(index) == signature) {
        if (found != null) {
          throw bad("duplicate ICC tag");
        }
        found = profile.slice(profile.getInt(index + 4), profile.getInt(index + 8));
      }
    }
    return found;
  }

  Optional<String> description() throws TextureFormatException {
    var tag = tag(0x64657363);
    if (tag == null) {
      return Optional.empty();
    }
    if (tag.getInt(0) == 0x64657363) { // textDescriptionType
      if (tag.limit() < 12) {
        throw bad("short ICC description");
      }
      int n = tag.getInt(8);
      if (n < 1 || n > tag.limit() - 12) {
        throw bad("ICC description length");
      }
      return Optional.of(StandardCharsets.ISO_8859_1.decode(tag.slice(12, n - 1)).toString());
    }
    if (tag.getInt(0) == 0x6d6c7563) { // multiLocalizedUnicodeType
      if (tag.limit() < 16) {
        throw bad("short ICC mluc");
      }
      int n = tag.getInt(8);
      int stride = tag.getInt(12);
      if (n < 0 || stride < 12 || n > (tag.limit() - 16) / stride) {
        throw bad("ICC mluc table");
      }
      String first = null;
      for (int i = 0; i < n; i++) {
        int pos = 16 + i * stride;
        int size = tag.getInt(pos + 4), start = tag.getInt(pos + 8);
        if (size < 0 || (size & 1) != 0 || start < 16 + n * stride || start > tag.limit() - size) {
          throw bad("ICC mluc string bounds");
        }
        if (i == 0) {
          first = StandardCharsets.UTF_16BE.decode(tag.slice(start, size)).toString();
        }
      }
      return Optional.ofNullable(first);
    }
    return Optional.empty();
  }

  ColorSpace classify() throws TextureFormatException {
    int model = profile.getInt(16);
    int[] curves;
    if (model == 0x47524159) {
      curves = new int[] {0x6b545243}; // GRAY, kTRC
    } else if (model == 0x52474220 && profile.getInt(20) == 0x58595a20) {
      curves = TRC;
      for (int c = 0; c < 3; c++) {
        var xyz = tag(XYZ[c]);
        if (xyz == null || xyz.getInt(0) != 0x58595a20) {
          return null;
        }
        if (xyz.limit() < 20) {
          throw bad("ICC XYZ length");
        }
        for (int i = 0; i < 3; i++) {
          if (Math.abs(fixed(xyz, 8 + 4 * i) - D50[c][i]) > 0.002) {
            return null;
          }
        }
      }
    } else {
      return null;
    }
    boolean srgb = true, linear = true;
    for (int id : curves) {
      var curve = tag(id);
      if (curve == null) {
        return null;
      }
      for (int code = 0; code <= 255; code++) {
        double x = code / 255.0;
        double y = evaluate(curve, x);
        srgb &= Math.abs(y - Transfer.fromSrgb8(code)) <= 2 / 255.0;
        linear &= Math.abs(y - x) <= 1 / 65535.0;
      }
    }
    return srgb ? ColorSpace.SRGB : linear ? ColorSpace.LINEAR : null;
  }

  private static double fixed(ByteBuffer bytes, int offset) {
    return bytes.getInt(offset) / 65536.0;
  }

  private double evaluate(ByteBuffer t, double x) throws TextureFormatException {
    if (t.limit() < 12) {
      throw bad("ICC curve header");
    }
    if (t.getInt(0) == 0x63757276) { // curveType
      int n = t.getInt(8);
      if (n < 0 || n > (t.limit() - 12) / 2) {
        throw bad("ICC sampled curve size");
      }
      if (n == 0) {
        return x;
      }
      if (n == 1) {
        return StrictMath.pow(x, (t.getShort(12) & 65535) / 256.0);
      }
      double position = x * (n - 1);
      int lo = (int) position;
      int a = t.getShort(12 + 2 * lo) & 65535;
      int b = t.getShort(12 + 2 * Math.min(n - 1, lo + 1)) & 65535;
      return (a + (position - lo) * (b - a)) / 65535.0;
    }
    if (t.getInt(0) != 0x70617261) { // parametricCurveType
      return Double.NaN;
    }
    int kind = t.getShort(8) & 65535;
    int required = switch (kind) {
      case 0 -> 1;
      case 1 -> 3;
      case 2 -> 4;
      case 3 -> 5;
      case 4 -> 7;
      default -> 0;
    };
    if (required == 0) {
      return Double.NaN;
    }
    if (t.limit() < 12 + 4 * required) {
      throw bad("ICC parametric curve size");
    }
    double g = fixed(t, 12);
    if (kind == 0) {
      return StrictMath.pow(x, g);
    }
    double a = fixed(t, 16), b = fixed(t, 20);
    double c = kind >= 2 ? fixed(t, 24) : 0;
    if (kind <= 2) {
      return x >= -b / a ? StrictMath.pow(a * x + b, g) + c : c;
    }
    double d = fixed(t, 28);
    double e = kind == 4 ? fixed(t, 32) : 0;
    double f = kind == 4 ? fixed(t, 36) : 0;
    return x >= d ? StrictMath.pow(a * x + b, g) + e : c * x + f;
  }
}
