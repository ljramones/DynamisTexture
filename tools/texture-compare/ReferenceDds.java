import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Comparison-tool reader for single-surface reference DDS files. */
record ReferenceDds(VkFormat format, int width, int height, MemorySegment blocks) {
  static ReferenceDds read(Path path) throws IOException {
    byte[] data = Files.readAllBytes(path);
    var header = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    if (data.length < 128 || header.getInt(0) != 0x20534444 || header.getInt(4) != 124
        || header.getInt(76) != 32 || (header.getInt(80) & 4) == 0 || header.getInt(112) != 0) {
      throw new IOException("invalid compressed DDS header: " + path);
    }
    int w = header.getInt(16), h = header.getInt(12);
    String fourCC = new String(data, 84, 4, StandardCharsets.US_ASCII);
    int start = 128;
    VkFormat format;
    if (fourCC.equals("DX10")) {
      start = 148;
      if (data.length < start || header.getInt(132) != 3 || header.getInt(140) != 1) {
        throw new IOException("expected a single DX10 Texture2D: " + path);
      }
      format = switch (header.getInt(128)) {
        case 71 -> VkFormat.BC1_RGBA_UNORM_BLOCK;
        case 72 -> VkFormat.BC1_RGBA_SRGB_BLOCK;
        case 74 -> VkFormat.BC2_UNORM_BLOCK;
        case 75 -> VkFormat.BC2_SRGB_BLOCK;
        case 77 -> VkFormat.BC3_UNORM_BLOCK;
        case 78 -> VkFormat.BC3_SRGB_BLOCK;
        case 80 -> VkFormat.BC4_UNORM_BLOCK;
        case 81 -> VkFormat.BC4_SNORM_BLOCK;
        case 83 -> VkFormat.BC5_UNORM_BLOCK;
        case 84 -> VkFormat.BC5_SNORM_BLOCK;
        case 95 -> VkFormat.BC6H_UFLOAT_BLOCK;
        case 96 -> VkFormat.BC6H_SFLOAT_BLOCK;
        case 98 -> VkFormat.BC7_UNORM_BLOCK;
        case 99 -> VkFormat.BC7_SRGB_BLOCK;
        default -> throw new IOException("unexpected DXGI format: " + path);
      };
    } else {
      format = switch (fourCC) {
        case "DXT1" -> VkFormat.BC1_RGBA_UNORM_BLOCK;
        case "DXT3" -> VkFormat.BC2_UNORM_BLOCK;
        case "DXT5" -> VkFormat.BC3_UNORM_BLOCK;
        case "ATI1", "BC4U" -> VkFormat.BC4_UNORM_BLOCK;
        case "BC4S" -> VkFormat.BC4_SNORM_BLOCK;
        case "ATI2", "BC5U" -> VkFormat.BC5_UNORM_BLOCK;
        case "BC5S" -> VkFormat.BC5_SNORM_BLOCK;
        default -> throw new IOException("unexpected FourCC " + fourCC + ": " + path);
      };
    }
    long blocks = (long) Math.ceilDiv(w, 4) * Math.ceilDiv(h, 4);
    if (w <= 0 || h <= 0 || (data.length - start) % format.blockBytes() != 0
        || blocks != (data.length - start) / format.blockBytes()) {
      throw new IOException("invalid DDS level length: " + path);
    }
    return new ReferenceDds(format, w, h, MemorySegment.ofArray(data).asSlice(start));
  }
}
