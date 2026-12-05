package org.dynamisengine.texture.internal.png;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.image.TextureFormatException;

final class PngPixels {
  // PNG Third Edition, interlace method 1. Pass zero is the noninterlaced layout.
  private record Pass(int x, int y, int dx, int dy) {
    int columns(int width) {
      return (int) ((width - x + (long) dx - 1) / dx);
    }
    int rows(int height) {
      return (int) ((height - y + (long) dy - 1) / dy);
    }
  }
  private static final Pass[] PLAIN = {new Pass(0, 0, 1, 1)};
  private static final Pass[] ADAM7 = {new Pass(0, 0, 8, 8), new Pass(4, 0, 8, 8),
      new Pass(0, 4, 4, 8), new Pass(2, 0, 4, 4), new Pass(0, 2, 2, 4),
      new Pass(1, 0, 2, 2), new Pass(0, 1, 1, 2)};
  private static final ValueLayout.OfShort LE =
      ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private final PngDecoder png;
  private final PixelFormat format;
  private final long stride;

  PngPixels(PngDecoder png) {
    this.png = png;
    boolean wide = png.depth == 16;
    format = switch (png.type) {
      case 0 -> png.transparency == null ? (wide ? PixelFormat.R16_UNORM : PixelFormat.R8_UNORM)
          : (wide ? PixelFormat.RGBA16_UNORM : PixelFormat.RGBA8_UNORM);
      case 2, 3 -> png.transparency == null ? (wide ? PixelFormat.RGB16_UNORM : PixelFormat.RGB8_UNORM)
          : (wide ? PixelFormat.RGBA16_UNORM : PixelFormat.RGBA8_UNORM);
      default -> wide ? PixelFormat.RGBA16_UNORM : PixelFormat.RGBA8_UNORM;
    };
    stride = (long) png.width * format.bytesPerPixel();
  }

  Image decode(ColorSpace space) throws TextureFormatException {
    Pass[] passes = png.interlaced ? ADAM7 : PLAIN;
    long expected = 0;
    for (Pass pass : passes) {
      int w = pass.columns(png.width);
      if (w > 0) {
        long length = (1L + rowBytes(w)) * pass.rows(png.height);
        if (length > Long.MAX_VALUE - expected) {
          throw png.limit("scanline byte count");
        }
        expected += length;
      }
    }
    // Check exact length and Adler-32 before allocating the image or a large scanline.
    try (var in = new IdatInput(png)) {
      byte[] scratch = new byte[8192];
      long remaining = expected;
      while (true) {
        int n = in.read(scratch, 0, (int) Math.min(scratch.length, Math.min(remaining, 8192) + 1));
        if (n < 0) {
          break;
        }
        remaining -= n;
        if (remaining < 0) {
          throw png.bad("IDAT exceeds " + expected + " scanline bytes by at least "
              + (-remaining) + " observed byte(s)");
        }
      }
      if (remaining != 0) {
        throw png.bad("IDAT shorter than expected");
      }
    }
    var pixels = png.options.allocator().allocate(stride * png.height, format.bytesPerChannel());
    try (var in = new IdatInput(png)) {
      for (Pass pass : passes) {
        int w = pass.columns(png.width);
        int h = pass.rows(png.height);
        if (w > 0 && h > 0) {
          decodePass(in, pixels, pass, w, h);
        }
      }
    }
    return new Image(png.width, png.height, format, space, stride, pixels);
  }

  private int rowBytes(int width) throws TextureFormatException {
    long bytes = ((long) width * png.channels * png.depth + 7) / 8;
    if (bytes > Integer.MAX_VALUE - 16) {
      throw png.limit("scanline exceeds array limit");
    }
    return (int) bytes;
  }

  private void decodePass(IdatInput in, MemorySegment pixels, Pass pass, int w, int h)
      throws TextureFormatException {
    int length = rowBytes(w);
    byte[] row = new byte[length + 1];
    byte[] previous = new byte[length + 1];
    int step = Math.max(1, (png.channels * png.depth + 7) / 8);
    for (int y = 0; y < h; y++) {
      in.readFully(row, row.length);
      int filter = row[0] & 255;
      if (filter > 4) {
        throw png.bad("unknown scanline filter");
      }
      for (int i = 1; filter != 0 && i <= length; i++) {
        int a = i > step ? row[i - step] & 255 : 0;
        int b = previous[i] & 255;
        int c = i > step ? previous[i - step] & 255 : 0;
        int delta = switch (filter) {
          case 1 -> a;
          case 2 -> b;
          case 3 -> (a + b) / 2;
          default -> paeth(a, b, c);
        };
        row[i] += (byte) delta;
      }
      long base = (pass.y + (long) y * pass.dy) * stride;
      for (int x = 0; x < w; x++) {
        long dest = base + (pass.x + (long) x * pass.dx) * format.bytesPerPixel();
        pixel(row, (long) x * png.channels, pixels, dest);
      }
      byte[] swap = row;
      row = previous;
      previous = swap;
    }
  }

  private static int paeth(int a, int b, int c) {
    int pa = Math.abs(b - c);
    int pb = Math.abs(a - c);
    int pc = Math.abs(a + b - 2 * c);
    return pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
  }

  private int sample(byte[] row, long index) {
    int depth = png.depth;
    int i = 1 + (int) (index * depth / 8);
    if (depth == 16) {
      return (row[i] & 255) << 8 | (row[i + 1] & 255);
    }
    if (depth == 8) {
      return row[i] & 255;
    }
    return (row[i] >>> (8 - depth - (int) (index * depth % 8))) & ((1 << depth) - 1);
  }

  private void pixel(byte[] row, long index, MemorySegment out, long dest)
      throws TextureFormatException {
    int first = sample(row, index);
    if (png.type == 3) {
      if (first >= png.palette.limit() / 3) {
        throw png.bad("palette index outside PLTE");
      }
      for (int i = 0; i < 3; i++) {
        out.set(ValueLayout.JAVA_BYTE, dest + i, png.palette.get(first * 3 + i));
      }
      if (format.hasAlpha()) {
        byte a = first < png.transparency.limit() ? png.transparency.get(first) : (byte) 255;
        out.set(ValueLayout.JAVA_BYTE, dest + 3, a);
      }
      return;
    }
    int max = (1 << png.depth) - 1;
    boolean gray = png.type == 0 || png.type == 4;
    boolean match = png.transparency != null;
    for (int c = 0; c < (gray ? 1 : 3); c++) {
      int raw = c == 0 ? first : sample(row, index + c);
      if (match) {
        match = raw == (png.transparency.getShort(c * 2) & 65535);
      }
      int value = png.depth < 8 ? raw * 255 / max : raw;
      put(out, dest, c, value);
      if (gray && format.hasAlpha()) {
        put(out, dest, 1, value);
        put(out, dest, 2, value);
      }
    }
    if (format.hasAlpha()) {
      int alpha = png.transparency != null ? (match ? 0 : png.depth == 16 ? 65535 : 255)
          : sample(row, index + png.channels - 1);
      put(out, dest, 3, alpha);
    }
  }

  private void put(MemorySegment out, long dest, int channel, int value) {
    if (png.depth == 16) {
      out.set(LE, dest + channel * 2L, (short) value);
    } else {
      out.set(ValueLayout.JAVA_BYTE, dest + channel, (byte) value);
    }
  }
}
