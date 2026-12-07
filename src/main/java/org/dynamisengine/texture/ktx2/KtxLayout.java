package org.dynamisengine.texture.ktx2;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** KTX 2.0 header and Khronos basic-format descriptor fields. */
final class KtxLayout {
  static final byte[] ID = {(byte) 0xab, 0x4b, 0x54, 0x58, 0x20, 0x32, 0x30, (byte) 0xbb,
      0x0d, 0x0a, 0x1a, 0x0a};
  static final int HEADER = 80;
  static final int INDEX_ENTRY = 24;

  private KtxLayout() {}

  static ByteBuffer buffer(int bytes) {
    return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
  }

  static long align(long value, int multiple) {
    return Math.addExact(value, Math.floorMod(-value, multiple));
  }

  static byte[] descriptor(VkFormat format) {
    // Khronos Data Format Specification 1.4, sections 5.6.1–5.6.5 (tables 30–44)
    // and 5.6.7: block models, channel IDs, sample ranges and bounds.
    int[] channels = switch (format) {
      case R16G16B16A16_SFLOAT, R32G32B32A32_SFLOAT -> new int[]{0xc0, 0xc1, 0xc2, 0xcf};
      case B10G11R11_UFLOAT_PACK32 -> new int[]{0x80, 0x81, 0x82};
      case E5B9G9R9_UFLOAT_PACK32 -> new int[]{0, 0x20, 1, 0x21, 2, 0x22};
      case BC6H_UFLOAT_BLOCK -> new int[]{0x80};
      case BC6H_SFLOAT_BLOCK -> new int[]{0xc0};
      case R8G8B8A8_UNORM, R8G8B8A8_SRGB -> new int[]{0, 1, 2, 15};
      case BC1_RGBA_UNORM_BLOCK, BC1_RGBA_SRGB_BLOCK -> new int[]{1};
      case BC2_UNORM_BLOCK, BC2_SRGB_BLOCK, BC3_UNORM_BLOCK, BC3_SRGB_BLOCK -> new int[]{15, 0};
      case BC5_UNORM_BLOCK, BC5_SNORM_BLOCK -> new int[]{0, 1};
      default -> new int[]{0};
    };
    boolean signed = format == VkFormat.BC4_SNORM_BLOCK || format == VkFormat.BC5_SNORM_BLOCK;
    int bits = format.blockBytes() * 8 / channels.length;
    int blockSize = 24 + 16 * channels.length;
    var dfd = buffer(4 + blockSize);
    dfd.putInt(dfd.capacity()).putInt(0).putShort((short) 2).putShort((short) blockSize);
    dfd.put((byte) format.model).put((byte) 1).put((byte) (format.srgb ? 2 : 1)).put((byte) 0);
    dfd.putInt(format.compressed ? 0x0303 : 0);
    dfd.putInt(format.blockBytes()).putInt(0);
    for (int i = 0; i < channels.length; i++) {
      int channel = channels[i];
      if (channel == 15 && format.srgb) {
        channel |= 0x10; // Alpha is linear even for sRGB colour.
      }
      if (signed) {
        channel |= 0x40;
      }
      int length = bits;
      int offset = i * bits;
      int lower = signed ? Integer.MIN_VALUE : 0;
      int upper = signed ? Integer.MAX_VALUE : format.compressed ? -1 : 255;
      if ((channel & 0x80) != 0) {
        lower = (channel & 0x40) != 0 ? Float.floatToRawIntBits(-1f) : 0;
        upper = Float.floatToRawIntBits(1f);
        if (format == VkFormat.B10G11R11_UFLOAT_PACK32) {
          offset = 11 * i;
          length = i == 2 ? 10 : 11;
        }
      } else if (format == VkFormat.E5B9G9R9_UFLOAT_PACK32) {
        // KHR_DF_SAMPLE_DATATYPE_EXPONENT aliases the five exponent bits in each RGB pair.
        boolean exponent = (channel & 0x20) != 0;
        offset = exponent ? 27 : (i / 2) * 9;
        length = exponent ? 5 : 9;
        lower = exponent ? 15 : 0;
        upper = exponent ? 31 : 0x2100;
      }
      dfd.putShort((short) offset).put((byte) (length - 1)).put((byte) channel);
      dfd.putInt(0).putInt(lower).putInt(upper);
    }
    return dfd.array();
  }
}
