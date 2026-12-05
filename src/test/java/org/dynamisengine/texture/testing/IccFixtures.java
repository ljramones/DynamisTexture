package org.dynamisengine.texture.testing;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.dynamisengine.texture.testing.PngChunkWriter.Chunk;

/** Test profiles assembled from ICC.1 tag encodings and independently tabulated colorants. */
public final class IccFixtures {
  private IccFixtures() {}
  private static final double[][] SRGB = {{.4361,.2225,.0139},{.3851,.7169,.0971},{.1431,.0606,.7142}};
  private static final double[][] ADOBE = {{.6097,.3111,.0195},{.2053,.6257,.0609},{.1492,.0632,.7448}};

  public static byte[] profile(boolean adobe, boolean gray, String curve) {
    Map<String, byte[]> tags = new LinkedHashMap<>();
    ByteBuffer trc;
    switch (curve) {
      case "para" -> {
        trc = ByteBuffer.allocate(32).putInt(0x70617261).putInt(0).putShort((short) 3).putShort((short) 0);
        for (double v : new double[] {2.4, 1/1.055, .055/1.055, 1/12.92, .04045}) {
          trc.putInt((int) Math.round(v * 65536));
        }
      }
      case "table" -> {
        trc = ByteBuffer.allocate(12 + 2048).putInt(0x63757276).putInt(0).putInt(1024);
        for (int i = 0; i < 1024; i++) {
          double v = i / 1023.0;
          double y = v < 0.04045 ? v / 12.92 : StrictMath.pow((v + .055) / 1.055, 2.4);
          trc.putShort((short) Math.round(y * 65535));
        }
      }
      default -> trc = ByteBuffer.allocate(16).putInt(0x63757276).putInt(0).putInt(1)
          .putShort((short) (adobe ? 563 : 256));
    }
    if (gray) { tags.put("kTRC", trc.array()); }
    else {
      for (int i = 0; i < 3; i++) {
        String channel = "rgb".substring(i, i + 1);
        var xyz = ByteBuffer.allocate(20).putInt(0x58595a20).putInt(0);
        for (double v : (adobe ? ADOBE : SRGB)[i]) { xyz.putInt((int) Math.round(v * 65536)); }
        tags.put(channel + "XYZ", xyz.array());
        tags.put(channel + "TRC", trc.array());
      }
    }
    int next = 132 + tags.size() * 12;
    int length = next + tags.values().stream().mapToInt(a -> (a.length + 3) & ~3).sum();
    var b = ByteBuffer.allocate(length);
    b.putInt(0, length).putInt(8, 0x04300000).putInt(12, 0x6d6e7472)
        .putInt(16, gray ? 0x47524159 : 0x52474220).putInt(20, 0x58595a20)
        .putInt(36, 0x61637370).putInt(128, tags.size()).position(132);
    for (var tag : tags.entrySet()) {
      byte[] data = tag.getValue();
      b.put(tag.getKey().getBytes(StandardCharsets.US_ASCII)).putInt(next).putInt(data.length);
      b.put(next, data);
      next += (data.length + 3) & ~3;
    }
    return b.array();
  }
  public static Chunk chunk(byte[] profile) {
    byte[] zipped = PngChunkWriter.zip(profile);
    byte[] name = "test profile".getBytes(StandardCharsets.US_ASCII);
    return new Chunk("iCCP", ByteBuffer.allocate(name.length + 2 + zipped.length)
        .put(name).putShort((short) 0).put(zipped).array());
  }
}
