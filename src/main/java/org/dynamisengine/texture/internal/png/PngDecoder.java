package org.dynamisengine.texture.internal.png;

import static org.dynamisengine.texture.image.TextureFormatException.Reason.LIMIT_EXCEEDED;
import static org.dynamisengine.texture.image.TextureFormatException.Reason.MALFORMED;
import static org.dynamisengine.texture.image.TextureFormatException.Reason.UNSUPPORTED;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.DecodedImage;
import org.dynamisengine.texture.image.DecodeLimits;
import org.dynamisengine.texture.image.TextureFormatException;

/** Validates the container before decoding pixels. Offsets refer to the source buffer's slice. */
public final class PngDecoder {
  private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.BIG_ENDIAN);
  final MemorySegment bytes;
  final String source;
  final DecodeOptions options;
  final PngColour colour;
  int width;
  int height;
  int depth;
  int type;
  int channels;
  boolean interlaced;
  ByteBuffer palette;
  ByteBuffer transparency;
  long firstIdat = -1;
  long endIdat;
  private long metadataBytes;
  long offset;

  public PngDecoder(MemorySegment bytes, String source, DecodeOptions options) {
    this.bytes = bytes;
    this.source = source;
    this.options = options;
    this.colour = new PngColour(this);
  }

  public DecodedImage decode() throws TextureFormatException {
    var crc = new CRC32();
    for (offset = 8; offset <= bytes.byteSize() - 12;) {
      int size = intAt(offset);
      if (size < 0 || size > bytes.byteSize() - offset - 12) {
        throw bad("chunk length");
      }
      int name = intAt(offset + 4);
      long next = offset + 12 + size;
      ByteBuffer data = slice(offset + 8, size);
      crc.reset();
      crc.update(slice(offset + 4, 4));
      crc.update(data.duplicate());
      if ((int) crc.getValue() != intAt(next - 4)) {
        throw bad("chunk CRC-32");
      }
      for (int shift = 0; shift < 32; shift += 8) {
        int ch = (name >>> shift) & 255;
        if (!(ch >= 'A' && ch <= 'Z' || ch >= 'a' && ch <= 'z')) {
          throw bad("chunk name");
        }
      }
      if (offset == 8 && name != 0x49484452) {
        throw bad("IHDR must be first");
      }
      switch (name) {
        case 0x49484452 -> header(data); // IHDR
        case 0x504c5445 -> palette(data); // PLTE
        case 0x74524e53 -> transparency(data); // tRNS
        case 0x49444154 -> { // IDAT
          if (type == 3 && palette == null) {
            throw bad("indexed IDAT without PLTE");
          }
          if (firstIdat < 0) {
            firstIdat = offset;
          } else if (offset != endIdat) {
            throw bad("nonconsecutive IDAT");
          }
          endIdat = next;
        }
        case 0x49454e44 -> { // IEND
          if (size != 0 || firstIdat < 0) {
            throw bad("invalid IEND or missing IDAT");
          }
          var metadata = colour.resolve();
          var space = options.colorSpaceOverride().or(() -> metadata.declaredColorSpace())
              .orElseThrow(() -> unsupported("unsupported declared colour space"));
          offset = firstIdat;
          return new DecodedImage(new PngPixels(this).decode(space), metadata);
        }
        default -> {
          if ((name & 0x20000000) == 0) {
            throw unsupported("unknown critical chunk");
          }
          if (colour.recognizes(name)) {
            if (palette != null || firstIdat >= 0) {
              throw bad("late colour declaration");
            }
            metadataBytes += size;
            if (metadataBytes > options.limits().maxMetadataBytes()) {
              throw limit("metadata");
            }
            colour.accept(name, data);
          }
        }
      }
      offset = next;
    }
    throw bad("missing IEND or truncated chunk");
  }

  int intAt(long position) {
    return bytes.get(INT, position);
  }

  ByteBuffer slice(long position, int length) {
    return bytes.asSlice(position, length).asByteBuffer();
  }

  private void header(ByteBuffer h) throws TextureFormatException {
    if (offset != 8 || h.remaining() != 13) {
      throw bad("invalid IHDR");
    }
    width = h.getInt();
    height = h.getInt();
    if (width <= 0 || height <= 0) {
      throw bad("invalid dimensions");
    }
    DecodeLimits limits = options.limits();
    if (width > limits.maxWidth() || height > limits.maxHeight()
        || (long) width * height > limits.maxPixels()) {
      throw limit("dimensions");
    }
    depth = h.get() & 255;
    type = h.get() & 255;
    channels = switch (type) {
      case 0, 3 -> 1;
      case 2 -> 3;
      case 4 -> 2;
      case 6 -> 4;
      default -> throw bad("colour type");
    };
    if (!(depth == 8 || depth == 16 && type != 3
        || (depth == 1 || depth == 2 || depth == 4) && (type == 0 || type == 3))) {
      throw bad("bit depth and colour type");
    }
    if (h.get() != 0 || h.get() != 0) {
      throw bad("compression or filter method");
    }
    int interlace = h.get();
    if (interlace != 0 && interlace != 1) {
      throw bad("interlace method");
    }
    interlaced = interlace == 1;
    checkDecodedSize(switch (type) {
      case 0 -> 1;
      case 2, 3 -> 3;
      default -> 4;
    });
  }

  private void checkDecodedSize(int outputChannels) throws TextureFormatException {
    long stride = (long) width * outputChannels * (depth == 16 ? 2 : 1);
    if (stride > options.limits().maxDecodedBytes() / height) {
      throw limit("decoded byte count");
    }
  }

  private void palette(ByteBuffer data) throws TextureFormatException {
    int size = data.remaining();
    if (palette != null || transparency != null || firstIdat >= 0 || type == 0 || type == 4
        || size == 0 || size % 3 != 0 || size > 768 || type == 3 && size / 3 > 1 << depth) {
      throw bad("invalid PLTE");
    }
    palette = data;
  }

  private void transparency(ByteBuffer data) throws TextureFormatException {
    int size = data.remaining();
    if (transparency != null || firstIdat >= 0) {
      throw bad("duplicate or late tRNS");
    }
    boolean valid = switch (type) {
      case 0 -> size == 2;
      case 2 -> size == 6;
      case 3 -> palette != null && size > 0 && size <= palette.remaining() / 3;
      default -> false;
    };
    if (!valid) {
      throw bad("invalid tRNS");
    }
    if (type != 3) {
      for (int i = 0; i < size; i += 2) {
        if ((data.getShort(i) & 65535) >= 1 << depth) {
          throw bad("tRNS key outside bit depth");
        }
      }
    }
    transparency = data;
    checkDecodedSize(4);
  }

  TextureFormatException bad(String message) {
    return new TextureFormatException(MALFORMED, source, offset, message);
  }
  TextureFormatException limit(String message) {
    return new TextureFormatException(LIMIT_EXCEEDED, source, offset, message);
  }
  TextureFormatException unsupported(String message) {
    return new TextureFormatException(UNSUPPORTED, source, offset, message);
  }
}
