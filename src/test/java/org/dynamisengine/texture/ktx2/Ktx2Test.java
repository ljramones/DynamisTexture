package org.dynamisengine.texture.ktx2;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.TextureFormatException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class Ktx2Test {
  // Khronos Data Format 1.4 tables 30–44, in wire order, including sample qualifiers.
  @ParameterizedTest
  @CsvSource({
      "BC1_RGB_UNORM_BLOCK,  128,1, 8, 0,-1", "BC1_RGB_SRGB_BLOCK,  128,2, 8, 0,-1",
      "BC1_RGBA_UNORM_BLOCK, 128,1, 8, 1,-1", "BC1_RGBA_SRGB_BLOCK, 128,2, 8, 1,-1",
      "BC2_UNORM_BLOCK,      129,1,16,15, 0", "BC2_SRGB_BLOCK,      129,2,16,31, 0",
      "BC3_UNORM_BLOCK,      130,1,16,15, 0", "BC3_SRGB_BLOCK,      130,2,16,31, 0",
      "BC4_UNORM_BLOCK,      131,1, 8, 0,-1", "BC4_SNORM_BLOCK,     131,1, 8,64,-1",
      "BC5_UNORM_BLOCK,      132,1,16, 0, 1", "BC5_SNORM_BLOCK,     132,1,16,64,65"
  })
  void descriptorMatchesSpecification(VkFormat format, int model, int transfer, int bytes,
      int firstChannel, int secondChannel) {
    var descriptor = ByteBuffer.wrap(KtxLayout.descriptor(format)).order(ByteOrder.LITTLE_ENDIAN);
    int length = secondChannel < 0 ? 44 : 60;
    assertEquals(length, descriptor.remaining());
    assertEquals(length, descriptor.getInt());
    assertEquals(0, descriptor.getInt()); // Khronos vendor, basic descriptor
    assertEquals(2, descriptor.getShort());
    assertEquals(length - 4, descriptor.getShort());
    assertEquals(model | (1 << 8) | (transfer << 16), descriptor.getInt()); // BT.709 primaries
    assertEquals(0x0303, descriptor.getInt()); // 4×4×1×1 texels
    assertEquals(bytes, descriptor.getLong()); // only plane 0 holds data
    for (int offset = 0; descriptor.hasRemaining(); offset += 64) {
      int channel = offset == 0 ? firstChannel : secondChannel;
      assertEquals(offset, descriptor.getShort());
      assertEquals(63, descriptor.get());
      assertEquals(channel, Byte.toUnsignedInt(descriptor.get()));
      assertEquals(0, descriptor.getInt()); // sample position
      assertEquals(channel >= 64 ? Integer.MIN_VALUE : 0, descriptor.getInt());
      assertEquals(channel >= 64 ? Integer.MAX_VALUE : -1, descriptor.getInt());
    }
  }

  @Test void mapsKhronosFixtureAndMatchesPngLevelZero() throws Exception {
    var png = ImageDecoders.decode(KtxFixtures.ROOT.resolve("mip/plant-leaves.png"),
        DecodeOptions.defaults()).image();
    Ktx2Texture mapped;
    try (var arena = Arena.ofConfined()) {
      mapped = Ktx2Reader.read(KtxFixtures.EXTERNAL, arena);
      assertEquals(VkFormat.R8G8B8A8_SRGB, mapped.knownFormat().orElseThrow());
      assertEquals(128, mapped.width());
      assertEquals(128, mapped.height());
      assertEquals(8, mapped.levels().size());
      for (int i = 0; i < 8; i++) {
        assertEquals((128 >> i) * (128 >> i) * 4, mapped.levels().get(i).byteSize());
        assertTrue(mapped.levels().get(i).isMapped());
        assertTrue(mapped.levels().get(i).isReadOnly());
      }
      assertEquals(-1, png.pixels().mismatch(mapped.levels().getFirst()));
      assertTrue(new String(mapped.keyValues().get("KTXwriter"), StandardCharsets.UTF_8)
          .startsWith("ktx create v4.4.2"));
    }
    assertThrows(IllegalStateException.class,
        () -> mapped.levels().getFirst().get(ValueLayout.JAVA_BYTE, 0));
  }

  @ParameterizedTest(name = "{0} {1}x{2} full={3}")
  @MethodSource("org.dynamisengine.texture.ktx2.KtxFixtures#cases")
  void roundTripPreservesAllLevelsAndContainerBytes(VkFormat format, int w, int h, boolean full)
      throws Exception {
    var source = KtxFixtures.texture(format, w, h, full);
    byte[] encoded = KtxFixtures.write(source);
    var read = Ktx2Reader.read(ByteBuffer.wrap(encoded), "roundtrip");
    assertEquals(format.value(), read.vkFormat());
    assertEquals(w, read.width());
    assertEquals(h, read.height());
    assertEquals(source.levels().size(), read.levels().size());
    for (int i = 0; i < read.levels().size(); i++) {
      assertEquals(-1, read.levels().get(i).mismatch(source.levels().get(i)));
    }
    assertArrayEquals("DynamisTexture\0".getBytes(StandardCharsets.UTF_8),
        read.keyValues().get("KTXwriter"));
    assertArrayEquals(encoded, KtxFixtures.write(read));
  }

  @Test void metadataIsCopiedAndSortedByUnsignedUtf8() throws Exception {
    byte[] binary = {1, 0, 2};
    byte[] writer = "DynamisTexture cook 1\0".getBytes(StandardCharsets.UTF_8);
    var keys = new LinkedHashMap<String, byte[]>();
    keys.put("𐀀", binary);
    keys.put("\ue000", new byte[0]);
    keys.put("KTXwriter", writer);
    var levels = new ArrayList<>(List.of(MemorySegment.ofArray(new byte[4])));
    var texture = new Ktx2Texture(37, 1, 1, levels, keys);
    keys.clear();
    levels.clear();
    binary[0] = 9;
    texture.keyValues().get("𐀀")[2] = 0;
    byte[] encoded = KtxFixtures.write(texture);
    var bytes = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
    int pos = bytes.getInt(56);
    List<String> ordered = new ArrayList<>();
    while (pos < bytes.getInt(56) + bytes.getInt(60)) {
      int length = bytes.getInt(pos);
      int end = pos + 4;
      while (encoded[end] != 0) { end++; }
      ordered.add(new String(encoded, pos + 4, end - pos - 4, StandardCharsets.UTF_8));
      pos += 4 + ((length + 3) & ~3);
    }
    assertEquals(List.of("KTXwriter", "\ue000", "𐀀"), ordered);
    var result = Ktx2Reader.read(bytes, "keys");
    assertArrayEquals(new byte[]{1, 0, 2}, result.keyValues().get("𐀀"));
    assertArrayEquals(writer, result.keyValues().get("KTXwriter"));
    assertArrayEquals(encoded, KtxFixtures.write(result));
  }

  @Test void exposesUnknownFormatsAndSharesBufferSlices() throws Exception {
    byte[] ref = Files.readAllBytes(KtxFixtures.EXTERNAL);
    var parent = ByteBuffer.allocateDirect(ref.length + 7).order(ByteOrder.BIG_ENDIAN);
    parent.position(7).put(ref).flip().position(7);
    var le = parent.slice().order(ByteOrder.LITTLE_ENDIAN);
    le.putInt(12, 0x80001234);
    var result = Ktx2Reader.read(parent, "future-vk");
    assertEquals(7, parent.position());
    assertEquals(ByteOrder.BIG_ENDIAN, parent.order());
    assertTrue(result.knownFormat().isEmpty());
    assertEquals(0x80001234, result.vkFormat());
    le.put((int) le.getLong(80), (byte) 99);
    assertEquals(99, result.levels().getFirst().get(ValueLayout.JAVA_BYTE, 0));
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({"OFFSET,level extends outside", "OVERLAP,overlap", "DFD,DFD extends outside",
      "KEY_LENGTH,key/value length", "COUNT,too many mip", "WIDTH,zero width",
      "SUPER,supercompression", "LEVEL_SIZE,level length", "MAGIC,identifier",
      "DEPTH,single 2D", "LAYERS,single 2D", "FACES,single 2D"})
  void rejectsInvalidFieldWithSourceAndReason(String field, String detail) throws Exception {
    byte[] file = Files.readAllBytes(KtxFixtures.EXTERNAL);
    var b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
    switch (field) {
      case "OFFSET" -> b.putLong(80, file.length + 16L);
      case "OVERLAP" -> b.putLong(104, b.getLong(80));
      case "DFD" -> b.putInt(52, -1);
      case "KEY_LENGTH" -> b.putInt(b.getInt(56), -1);
      case "COUNT" -> b.putInt(40, 9);
      case "WIDTH" -> b.putInt(20, 0);
      case "SUPER" -> b.putInt(44, 1);
      case "LEVEL_SIZE" -> { b.putLong(88, 4); b.putLong(96, 4); }
      case "MAGIC" -> b.put(0, (byte) 0);
      case "DEPTH" -> b.putInt(28, 1);
      case "LAYERS" -> b.putInt(32, 2);
      case "FACES" -> b.putInt(36, 6);
      default -> throw new AssertionError(field);
    }
    var error = assertThrows(TextureFormatException.class, () -> Ktx2Reader.read(b, "invalid"));
    assertEquals("invalid", error.source());
    assertTrue(error.getMessage().contains(detail), error.toString());
    var unsupported = Set.of("SUPER", "DEPTH", "LAYERS", "FACES").contains(field);
    assertEquals(unsupported ? TextureFormatException.Reason.UNSUPPORTED
        : TextureFormatException.Reason.MALFORMED, error.reason());
  }

  @Test void oversizedFormatExtentRemainsAFormatErrorWithPermissiveLimits() throws Exception {
    byte[] file = KtxFixtures.write(KtxFixtures.texture(VkFormat.R8G8B8A8_UNORM, 1, 1, false));
    var b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
    b.putInt(20, Integer.MAX_VALUE).putInt(24, Integer.MAX_VALUE);
    var limits = new org.dynamisengine.texture.image.DecodeLimits(Integer.MAX_VALUE,
        Integer.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, 1024, 1024);
    var error = assertThrows(TextureFormatException.class, () -> Ktx2Reader.read(b, "extent", limits));
    assertEquals(TextureFormatException.Reason.MALFORMED, error.reason());
    assertTrue(error.getMessage().contains("level length"));
  }

  @Test void structuredMutationsStayBoundedAndSourceNamed() {
    assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
      var originals = new ArrayList<byte[]>();
      for (var format : VkFormat.values()) {
        originals.add(KtxFixtures.write(KtxFixtures.texture(format, 13, 5, true)));
      }
      var random = new Random(42);
      for (int i = 0; i < 10000; i++) {
        byte[] input = originals.get(random.nextInt(originals.size())).clone();
        var b = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN);
        int index = 80 + 24 * random.nextInt(b.getInt(40));
        int dfd = b.getInt(48);
        int kvd = b.getInt(56);
        switch (i % 8) {
          case 0 -> b.putInt(12 + 4 * random.nextInt(17), random.nextInt());
          case 1 -> b.putLong(index + 8 * random.nextInt(3), random.nextLong());
          case 2 -> System.arraycopy(input, 80, input, index, 24);
          case 3 -> {
            long first = b.getLong(80);
            b.putLong(80, b.getLong(index)).putLong(index, first);
          }
          case 4 -> b.put(dfd + random.nextInt(b.getInt(52)), (byte) random.nextInt());
          case 5 -> b.put(kvd + random.nextInt(b.getInt(60)), (byte) random.nextInt());
          case 6 -> input = Arrays.copyOf(input, random.nextInt(input.length));
          default -> b.putInt(kvd, random.nextInt(96));
        }
        try {
          var parsed = Ktx2Reader.read(ByteBuffer.wrap(input), "structured");
          assertFalse(parsed.levels().isEmpty());
        } catch (TextureFormatException e) {
          assertEquals("structured", e.source());
        }
      }
    });
  }
}
