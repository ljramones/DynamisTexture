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
      dfd.putShort((short) (i * bits)).put((byte) (bits - 1)).put((byte) channel);
      dfd.putInt(0).putInt(signed ? Integer.MIN_VALUE : 0);
      dfd.putInt(signed ? Integer.MAX_VALUE : format.compressed ? -1 : 255);
    }
    return dfd.array();
  }
}
