package org.dynamisengine.texture.bc;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import java.util.Objects;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.DecodeLimits;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.image.TextureFormatException;

/** Decodes Direct3D BC7 blocks to stored R, G, B and A bytes in scan order. */
public final class Bc7Decoder {
  private final BlockBits bits = new BlockBits();
  private final int[][] endpoint = new int[6][4];
  private final int[] first = new int[16];
  private final byte[] pixels = new byte[64];

  private Bc7Decoder() {}

  /** Decodes one block, including its partial-edge padding if present.
   *
   * @param block exactly 16 compressed bytes
   * @return 64 RGBA bytes in row-major order
   * @throws TextureFormatException if the block length is invalid
   */
  public static byte[] decodeBlock(MemorySegment block) throws TextureFormatException {
    if (block.byteSize() != 16) {
      throw malformed("expected one 16-byte block");
    }
    var decoder = new Bc7Decoder();
    decoder.unpack(block, 0);
    return decoder.pixels;
  }

  /** Decodes a single level and discards texels beyond its right and bottom edges.
   *
   * @param blocks row-major compressed blocks
   * @param width level width
   * @param height level height
   * @param space colour interpretation of the stored bytes
   * @return tightly packed RGBA8 image
   * @throws TextureFormatException if the dimensions or buffer extent are invalid
   */
  public static Image decode(MemorySegment blocks, int width, int height, ColorSpace space)
      throws TextureFormatException {
    Objects.requireNonNull(space);
    if (width < 1 || height < 1) {
      throw malformed("nonpositive level dimensions");
    }
    var limits = DecodeLimits.DEFAULT;
    if (width > limits.maxWidth() || height > limits.maxHeight()
        || (long) width * height > limits.maxPixels()) {
      throw new TextureFormatException(TextureFormatException.Reason.LIMIT_EXCEEDED,
          "BC7 level", -1, "dimensions exceed decoder limits");
    }
    int columns = Math.ceilDiv(width, 4);
    if (blocks.byteSize() != (long) columns * Math.ceilDiv(height, 4) * 16) {
      throw malformed("incorrect BC7 level length");
    }
    var decoder = new Bc7Decoder();
    var tile = MemorySegment.ofArray(decoder.pixels);
    long stride = 4L * width;
    var out = Arena.ofAuto().allocate(stride * height, 1);
    long offset = 0;
    for (int y = 0; y < height; y += 4) {
      for (int x = 0; x < width; x += 4) {
        decoder.unpack(blocks, offset);
        offset += 16;
        for (int row = 0; row < 4 && y + row < height; row++) {
          MemorySegment.copy(tile, 16L * row, out, stride * (y + row) + 4L * x,
              4L * Math.min(4, width - x));
        }
      }
    }
    return new Image(width, height, PixelFormat.RGBA8_UNORM, space, stride, out);
  }

  private static TextureFormatException malformed(String why) {
    return new TextureFormatException(TextureFormatException.Reason.MALFORMED, "BC7", -1, why);
  }

  private void unpack(MemorySegment input, long offset) {
    bits.readFrom(input, offset);
    int mode = 0;
    while (mode < 8 && bits.read(1) == 0) {
      mode++;
    }
    if (mode == 8) {
      Arrays.fill(pixels, (byte) 0);
      return;
    }
    int subsets = Bc7Format.SUBSETS[mode];
    int id = bits.read(Bc7Format.PARTITION_BITS[mode]);
    int partition = Bc7Format.partition(subsets, id);
    int secondBits = Bc7Format.SECOND_BITS[mode];
    int rotation = secondBits == 0 ? 0 : bits.read(2);
    int selection = mode == 4 ? bits.read(1) : 0;
    readEndpoints(mode, subsets * 2);
    int indexBits = Bc7Format.INDEX_BITS[mode];
    for (int i = 0; i < 16; i++) {
      int subset = (partition >>> (2 * i)) & 3;
      int anchor = Bc7Format.anchor(subsets, id, subset);
      first[i] = Bc7Format.WEIGHTS[indexBits][bits.read(indexBits - (i == anchor ? 1 : 0))];
    }
    for (int i = 0; i < 16; i++) {
      int end = 2 * ((partition >>> (2 * i)) & 3);
      int second = secondBits == 0 ? first[i]
          : Bc7Format.WEIGHTS[secondBits][bits.read(secondBits - (i == 0 ? 1 : 0))];
      for (int c = 0; c < 4; c++) {
        int w = (c == 3) == (selection == 0) ? second : first[i];
        int dest = c;
        if (rotation != 0) {
          if (c == 3) {
            dest = rotation - 1;
          } else if (c == rotation - 1) {
            dest = 3;
          }
        }
        pixels[4 * i + dest] = (byte) Bc7Format.mix(endpoint[end][c], endpoint[end + 1][c], w);
      }
    }
  }

  private void readEndpoints(int mode, int count) {
    for (int c = 0; c < 4; c++) {
      int precision = c == 3 ? Bc7Format.ALPHA_BITS[mode] : Bc7Format.RGB_BITS[mode];
      for (int e = 0; e < count; e++) {
        endpoint[e][c] = bits.read(precision);
      }
    }
    boolean extra = Bc7Format.pbits(mode);
    int p = 0;
    for (int e = 0; e < count; e++) {
      if (extra && (mode != 1 || (e & 1) == 0)) {
        p = bits.read(1);
      }
      for (int c = 0; c < 4; c++) {
        int precision = c == 3 ? Bc7Format.ALPHA_BITS[mode] : Bc7Format.RGB_BITS[mode];
        int value = endpoint[e][c];
        if (extra) {
          value = 2 * value + p;
        }
        endpoint[e][c] = precision == 0 ? 255
            : Bc7Format.expand(value, precision + (extra ? 1 : 0));
      }
    }
  }
}
