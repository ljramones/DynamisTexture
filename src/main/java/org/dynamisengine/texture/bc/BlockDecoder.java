package org.dynamisengine.texture.bc;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.DecodeLimits;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.image.TextureFormatException;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Decodes stored block components without applying a transfer function. */
public final class BlockDecoder {
  private final BlockFormat family;
  private final boolean punchThrough;
  private final PixelFormat output;
  private final byte[] tile;
  private final Bc6Unpack bc6;
  private final Bc7Unpack bc7;
  private final LegacyBlockDecoder legacy;

  private BlockDecoder(VkFormat format) {
    family = BlockFormat.of(format);
    punchThrough = format == VkFormat.BC1_RGBA_SRGB_BLOCK
        || format == VkFormat.BC1_RGBA_UNORM_BLOCK;
    output = switch (format) {
      case BC4_UNORM_BLOCK -> PixelFormat.R8_UNORM;
      case BC4_SNORM_BLOCK -> PixelFormat.R8_SNORM;
      case BC5_UNORM_BLOCK -> PixelFormat.RG8_UNORM;
      case BC5_SNORM_BLOCK -> PixelFormat.RG8_SNORM;
      case BC6H_UFLOAT_BLOCK, BC6H_SFLOAT_BLOCK -> PixelFormat.RGBA16_SFLOAT;
      default -> PixelFormat.RGBA8_UNORM;
    };
    tile = new byte[16 * output.bytesPerPixel()];
    bc7 = family == BlockFormat.BC7 ? new Bc7Unpack() : null;
    bc6 = output == PixelFormat.RGBA16_SFLOAT
        ? new Bc6Unpack(family == BlockFormat.BC6H_SFLOAT) : null;
    legacy = bc7 == null && bc6 == null ? new LegacyBlockDecoder() : null;
  }

  /** Decodes one complete 4×4 block in row-major component order.
   *
   * @param format compressed Vulkan format
   * @param block exactly one encoded block
   * @return interleaved stored codes, including any edge padding
   * @throws TextureFormatException if the supplied length is wrong
   */
  public static byte[] decodeBlock(VkFormat format, MemorySegment block)
      throws TextureFormatException {
    var decoder = new BlockDecoder(format);
    if (block.byteSize() != format.blockBytes()) {
      throw failure(format, TextureFormatException.Reason.MALFORMED, "incorrect block length");
    }
    decoder.unpack(block, 0);
    return decoder.tile;
  }

  /** Decodes a level, cropping unused texels at its right and bottom edges.
   *
   * @param format compressed Vulkan format
   * @param blocks encoded blocks in row-major order
   * @param width level width
   * @param height level height
   * @return tightly packed image in the format's transfer function
   * @throws TextureFormatException if dimensions or storage extent are invalid
   */
  public static Image decode(VkFormat format, MemorySegment blocks, int width, int height)
      throws TextureFormatException {
    final var decoder = new BlockDecoder(format);
    if (width < 1 || height < 1) {
      throw failure(format, TextureFormatException.Reason.MALFORMED,
          "nonpositive level dimensions");
    }
    var limits = DecodeLimits.DEFAULT;
    if (width > limits.maxWidth() || height > limits.maxHeight()
        || (long) width * height > limits.maxPixels()) {
      throw failure(format, TextureFormatException.Reason.LIMIT_EXCEEDED,
          "dimensions exceed decoder limits");
    }
    long count = (long) Math.ceilDiv(width, 4) * Math.ceilDiv(height, 4);
    if (blocks.byteSize() != count * format.blockBytes()) {
      throw failure(format, TextureFormatException.Reason.MALFORMED, "incorrect level length");
    }
    int pixelBytes = decoder.output.bytesPerPixel();
    long stride = (long) width * pixelBytes;
    var out = Arena.ofAuto().allocate(stride * height, 1);
    var tile = MemorySegment.ofArray(decoder.tile);
    long offset = 0;
    for (int y = 0; y < height; y += 4) {
      for (int x = 0; x < width; x += 4) {
        decoder.unpack(blocks, offset);
        offset += format.blockBytes();
        for (int row = 0; row < Math.min(4, height - y); row++) {
          long dst = stride * (y + row) + (long) x * pixelBytes;
          MemorySegment.copy(tile, (long) row * 4 * pixelBytes, out, dst,
              (long) Math.min(4, width - x) * pixelBytes);
        }
      }
    }
    var space = format.isSrgb() ? ColorSpace.SRGB : ColorSpace.LINEAR;
    return new Image(width, height, decoder.output, space, stride, out);
  }

  private void unpack(MemorySegment input, long offset) {
    if (bc6 != null) {
      bc6.unpack(input, offset, tile);
    } else if (bc7 != null) {
      bc7.unpack(input, offset, tile);
    } else {
      legacy.unpack(family, punchThrough, output.isSigned(), input, offset, tile);
    }
  }

  private static TextureFormatException failure(VkFormat format,
      TextureFormatException.Reason reason, String detail) {
    return new TextureFormatException(reason, format.name(), -1, detail);
  }
}
