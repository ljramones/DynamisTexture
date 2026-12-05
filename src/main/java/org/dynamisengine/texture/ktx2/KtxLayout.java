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
    int samples = format.compressed ? 1 : 4;
    int blockSize = 24 + 16 * samples;
    var dfd = buffer(4 + blockSize);
    dfd.putInt(dfd.capacity()).putInt(0).putShort((short) 2).putShort((short) blockSize);
    dfd.put((byte) (format.compressed ? 134 : 1)); // KHR_DF_MODEL_BC7 or RGBSDA
    dfd.put((byte) 1).put((byte) (format.srgb ? 2 : 1)).put((byte) 0);
    dfd.putInt(format.compressed ? 0x0303 : 0); // texel block dimensions minus one
    dfd.putInt(format.alignment()).putInt(0); // bytesPlane0, other planes empty
    for (int i = 0; i < samples; i++) {
      int channel = i == 3 ? 15 : i;
      if (i == 3 && format.srgb) {
        channel |= 0x10; // KHR_DF_SAMPLE_DATATYPE_LINEAR
      }
      dfd.putShort((short) (i * 8)).put((byte) (format.compressed ? 127 : 7)).put((byte) channel);
      dfd.putInt(0).putInt(0).putInt(format.compressed ? -1 : 255);
    }
    return dfd.array();
  }
}
