package org.dynamisengine.texture.internal.hdr;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.regex.Pattern;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.DecodedImage;
import org.dynamisengine.texture.decode.ImageMetadata;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.image.TextureFormatException;
import org.dynamisengine.texture.image.TextureFormatException.Reason;

/** Radiance picture header and the three COLR scanline encodings. */
public final class RadianceDecoder {
  private static final ValueLayout.OfFloat FLOAT =
      ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final ValueLayout.OfInt WORD =
      ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.BIG_ENDIAN);
  private static final Pattern RESOLUTION = Pattern.compile(
      "([+-])([XY])\\s+([0-9]+)\\s+([+-])([XY])\\s+([0-9]+)");
  private static final List<String> SIGNATURES = List.of("#?RADIANCE", "#?RGBE");
  private final MemorySegment data;
  private final String name;
  private final DecodeOptions options;
  private long pos;

  /** Creates a reader bounded by the supplied input segment and decode limits. */
  public RadianceDecoder(MemorySegment data, String name, DecodeOptions options) {
    this.data = data;
    this.name = name;
    this.options = options;
  }

  /** Identifies the two Radiance picture signatures before parsing the header. */
  public static boolean matches(MemorySegment data) {
    for (String sig : SIGNATURES) {
      if (data.byteSize() >= sig.length() && data.asSlice(0, sig.length()).mismatch(
          MemorySegment.ofArray(sig.getBytes(StandardCharsets.US_ASCII))) == -1) {
        return true;
      }
    }
    return false;
  }

  private record Metadata(Source source, List<String> radianceDeclarations)
      implements ImageMetadata {
    @Override
    public Source declaredSource() {
      return Source.RADIANCE;
    }

    @Override
    public Optional<ColorSpace> declaredColorSpace() {
      return Optional.of(ColorSpace.LINEAR);
    }

    @Override
    public OptionalDouble gamma() {
      return OptionalDouble.empty();
    }

    @Override
    public Optional<String> iccDescription() {
      return Optional.empty();
    }

  }

  /** Validates the picture and expands its ordered scanlines to straight RGBA floats. */
  public DecodedImage decode() throws TextureFormatException {
    if (!SIGNATURES.contains(line())) {
      throw bad("invalid Radiance signature");
    }
    var declarations = new ArrayList<String>();
    String field;
    while (!(field = line()).isEmpty()) {
      if (field.startsWith("FORMAT=") && !field.equals("FORMAT=32-bit_rle_rgbe")) {
        throw error(Reason.UNSUPPORTED, field);
      }
      if (field.startsWith("EXPOSURE=") || field.startsWith("COLORCORR=")
          || field.startsWith("PRIMARIES=")) {
        checkNumbers(field);
        declarations.add(field);
      }
    }
    var m = RESOLUTION.matcher(line().trim());
    if (!m.matches() || m.group(2).equals(m.group(5))) {
      throw bad("invalid resolution axes");
    }
    boolean majorX = m.group(2).equals("X");
    boolean majorForward = m.group(1).equals(majorX ? "+" : "-");
    boolean minorForward = m.group(4).equals(majorX ? "-" : "+");
    int rows = dimension(m.group(3));
    int cols = dimension(m.group(6));
    int w = majorX ? rows : cols;
    int h = majorX ? cols : rows;
    long count = (long) w * h;
    var limits = options.limits();
    if (w > limits.maxWidth() || h > limits.maxHeight() || count > limits.maxPixels()
        || count > limits.maxDecodedBytes() / 16) {
      throw error(Reason.LIMIT_EXCEEDED, "image dimensions");
    }
    long start = pos;
    // Validate all run counts before allocating from a caller-owned arena.
    for (int i = 0; i < rows; i++) {
      scanline(cols, null);
    }
    if (pos != data.byteSize()) {
      throw bad("trailing picture data");
    }
    pos = start;
    MemorySegment pixels = options.allocator().allocate(count * 16, 4);
    int[] row = new int[cols];
    for (int i = 0; i < rows; i++) {
      scanline(cols, row);
      int major = majorForward ? i : rows - 1 - i;
      for (int j = 0; j < cols; j++) {
        int minor = minorForward ? j : cols - 1 - j;
        long at = (majorX ? (long) minor * w + major : (long) major * w + minor) * 16;
        int word = row[j];
        int exponent = word & 255;
        // Compute the scale in binary64, including 2^-135 at exponent 1.
        double scale = exponent == 0 ? 0 : Math.scalb(1.0, exponent - 136);
        for (int c = 0; c < 3; c++) {
          int code = (word >>> (24 - 8 * c)) & 255;
          pixels.set(FLOAT, at + 4 * c, (float) ((code + 0.5) * scale));
        }
        pixels.set(FLOAT, at + 12, 1f);
      }
    }
    var space = options.colorSpaceOverride().orElse(ColorSpace.LINEAR);
    var source = options.colorSpaceOverride().isPresent()
        ? ImageMetadata.Source.OVERRIDE : ImageMetadata.Source.RADIANCE;
    var metadata = new Metadata(source, List.copyOf(declarations));
    var image = new Image(w, h, PixelFormat.RGBA32_SFLOAT, space, 16L * w, pixels);
    return new DecodedImage(image, metadata);
  }

  private void checkNumbers(String field) throws TextureFormatException {
    int count = field.startsWith("EXPOSURE=") ? 1 : field.startsWith("COLORCORR=") ? 3 : 8;
    String[] parts = field.substring(field.indexOf('=') + 1).trim().split("\\s+", count + 1);
    if (parts.length != count) {
      throw bad("invalid Radiance declaration");
    }
    try {
      for (String part : parts) {
        if (!Double.isFinite(Double.parseDouble(part))) {
          throw bad("invalid number");
        }
      }
    } catch (NumberFormatException ex) {
      throw bad("invalid Radiance declaration");
    }
  }

  private int dimension(String text) throws TextureFormatException {
    try {
      int value = Integer.parseInt(text);
      if (value == 0) {
        throw bad("zero dimension");
      }
      return value;
    } catch (NumberFormatException ex) {
      throw error(Reason.LIMIT_EXCEEDED, "dimension exceeds integer range");
    }
  }

  private String line() throws TextureFormatException {
    long start = pos;
    while (pos < data.byteSize()) {
      if (pos >= options.limits().maxMetadataBytes() || pos - start >= Integer.MAX_VALUE - 1) {
        throw error(Reason.LIMIT_EXCEEDED, "Radiance header size");
      }
      if (data.get(ValueLayout.JAVA_BYTE, pos++) == 10) {
        long length = pos - start - 1;
        if (length > 0 && data.get(ValueLayout.JAVA_BYTE, pos - 2) == 13) {
          length--;
        }
        byte[] bytes = data.asSlice(start, length).toArray(ValueLayout.JAVA_BYTE);
        return new String(bytes, StandardCharsets.US_ASCII);
      }
    }
    throw bad("unterminated Radiance header");
  }

  private void scanline(int width, int[] row) throws TextureFormatException {
    int first = word();
    if (width >= 8 && width <= 32767 && (first & 0xffff8000) == 0x02020000) {
      if ((first & 65535) != width) {
        throw bad("scanline length mismatch");
      }
      for (int c = 0; c < 4; c++) {
        plane(width, row, c);
      }
      return;
    }
    int x = 0;
    int previous = 0;
    int shift = 0;
    while (x < width) {
      int pixel = x == 0 ? first : word();
      if ((pixel >>> 8) == 0x010101) {
        if (x == 0 || shift >= 32) {
          throw bad("invalid old-RLE repeat");
        }
        long n = (long) (pixel & 255) << shift;
        if (n > width - x) {
          throw bad("old-RLE count exceeds scanline");
        }
        if (row != null) {
          Arrays.fill(row, x, x + (int) n, previous);
        }
        x += (int) n;
        shift += 8;
      } else {
        if (row != null) {
          row[x] = pixel;
        }
        previous = pixel;
        x++;
        shift = 0;
      }
    }
  }

  private void plane(int width, int[] row, int c) throws TextureFormatException {
    int x = 0;
    int shift = 24 - 8 * c;
    while (x < width) {
      int code = nextByte();
      boolean repeat = code > 128;
      int n = repeat ? code - 128 : code;
      if (n == 0 || n > width - x) {
        throw bad("invalid new-RLE packet");
      }
      require(repeat ? 1 : n);
      if (row != null) {
        for (int i = 0; i < n; i++) {
          int v = data.get(ValueLayout.JAVA_BYTE, pos + (repeat ? 0 : i)) & 255;
          row[x + i] = (c == 0 ? 0 : row[x + i]) | (v << shift);
        }
      }
      pos += repeat ? 1 : n;
      x += n;
    }
  }

  private void require(int n) throws TextureFormatException {
    if (n > data.byteSize() - pos) {
      throw bad("truncated scanline");
    }
  }

  private int word() throws TextureFormatException {
    require(4);
    int word = data.get(WORD, pos);
    pos += 4;
    return word;
  }

  private int nextByte() throws TextureFormatException {
    require(1);
    return data.get(ValueLayout.JAVA_BYTE, pos++) & 255;
  }

  private TextureFormatException bad(String detail) {
    return error(Reason.MALFORMED, detail);
  }

  private TextureFormatException error(Reason reason, String detail) {
    return new TextureFormatException(reason, name, pos, detail);
  }
}
