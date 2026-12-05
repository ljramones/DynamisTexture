package org.dynamisengine.texture.internal.png;

import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import org.dynamisengine.texture.image.TextureFormatException;

/** One zlib stream fed directly from the already validated, consecutive IDAT slices. */
final class IdatInput implements AutoCloseable {
  private final PngDecoder png;
  private final Inflater inflater = new Inflater();
  private long next;

  IdatInput(PngDecoder png) {
    this.png = png;
    next = png.firstIdat;
  }

  int read(byte[] target, int start, int length) throws TextureFormatException {
    while (!inflater.finished()) {
      if (inflater.needsInput()) {
        if (next >= png.endIdat) {
          throw png.bad("truncated IDAT zlib stream");
        }
        int count = png.intAt(next);
        inflater.setInput(png.slice(next + 8, count));
        next += 12L + count;
        if (count == 0) {
          continue;
        }
      }
      try {
        int n = inflater.inflate(target, start, length);
        if (n > 0) {
          return n;
        }
        if (inflater.needsDictionary() || !(inflater.finished() || inflater.needsInput())) {
          throw png.bad("invalid IDAT zlib stream");
        }
      } catch (DataFormatException e) {
        throw png.bad("invalid IDAT zlib stream: " + e.getMessage());
      }
    }
    return -1;
  }

  void readFully(byte[] row, int length) throws TextureFormatException {
    int filled = 0;
    while (filled < length) {
      int n = read(row, filled, length - filled);
      if (n < 0) {
        throw png.bad("short scanline");
      }
      filled += n;
    }
  }

  @Override public void close() {
    inflater.end();
  }
}
