package org.dynamisengine.texture.cook;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.List;
import org.dynamisengine.texture.bc.BlockDecoder;
import org.dynamisengine.texture.bc.BlockQuality;
import org.dynamisengine.texture.decode.DecodedImage;
import org.dynamisengine.texture.image.*;
import org.dynamisengine.texture.ktx2.VkFormat;
import org.dynamisengine.texture.mip.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MaterialSlotTest {
  private static final int UNIT = 1 << 24;
  private static final ValueLayout.OfInt Q24 = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  @ParameterizedTest @CsvSource({
      "DATA,BC4,BC4_UNORM_BLOCK", "DATA,BC4_SNORM,BC4_SNORM_BLOCK",
      "NORMAL,BC5,BC5_UNORM_BLOCK", "NORMAL,BC5_SNORM,BC5_SNORM_BLOCK",
      "DATA,AUTO,BC7_UNORM_BLOCK", "NORMAL,AUTO,BC5_UNORM_BLOCK",
      "COLOR,AUTO,BC7_SRGB_BLOCK", "COLOR_CUTOUT,AUTO,BC7_SRGB_BLOCK",
      "COLOR,BC1,BC1_RGB_SRGB_BLOCK", "COLOR,BC2,BC2_SRGB_BLOCK",
      "COLOR,BC3,BC3_SRGB_BLOCK", "COLOR,RGBA8,R8G8B8A8_SRGB"})
  void fileFormatFollowsUsageAndChoice(CookSettings.Usage usage, CookSettings.Format format, VkFormat expected) {
    var src = new Image(1, 1, PixelFormat.RGB8_UNORM, ColorSpace.SRGB, 3,
        MemorySegment.ofArray(new byte[] {127, (byte) 128, (byte) 255}));
    var texture = TextureCooker.cook(new DecodedImage(src, null), settings(usage, format, 0.5));
    assertEquals(expected, texture.knownFormat().orElseThrow());
  }

  @Test void scalarStorageRequiresLinearMaterialUsage() {
    for (var usage : List.of(CookSettings.Usage.COLOR, CookSettings.Usage.COLOR_CUTOUT)) {
      for (var format : List.of(CookSettings.Format.BC4, CookSettings.Format.BC4_SNORM,
          CookSettings.Format.BC5, CookSettings.Format.BC5_SNORM)) {
        assertThrows(IllegalArgumentException.class, () -> settings(usage, format, 0.5));
      }
    }
  }

  @Test void bc1UsesWorkingAlphaAtTheThresholdAndRejectsSmoothColour() throws TextureFormatException {
    try (var arena = Arena.ofConfined()) {
      var samples = arena.allocate(32, 4);
      samples.set(Q24, 12, UNIT / 2 - 1);
      samples.set(Q24, 28, UNIT / 2);
      var src = new Image(2, 1, PixelFormat.RGBA32_Q24, ColorSpace.LINEAR, 32, samples);
      var decoded = new DecodedImage(src, null);
      var error = assertThrows(IllegalArgumentException.class, () ->
          TextureCooker.cook(decoded, settings(CookSettings.Usage.COLOR, CookSettings.Format.BC1, 0.5)));
      assertTrue(error.getMessage().contains("BC3") && error.getMessage().contains("BC7"));
      var texture = TextureCooker.cook(decoded, settings(CookSettings.Usage.COLOR_CUTOUT, CookSettings.Format.BC1, 0.5));
      var level = BlockDecoder.decode(texture.knownFormat().orElseThrow(), texture.levels().getFirst(), 2, 1);
      assertEquals(0, level.pixels().get(ValueLayout.JAVA_BYTE, 3));
      assertEquals(255, level.pixels().get(ValueLayout.JAVA_BYTE, 7) & 255);
    }
  }

  @Test void bc1ColourMipmapsRoundTheFilteredBinaryMaskAtOneHalf() throws TextureFormatException {
    byte[] rgba = new byte[16];
    rgba[15] = (byte) 255;
    var source = new Image(4, 1, PixelFormat.RGBA8_UNORM, ColorSpace.LINEAR, 16,
        MemorySegment.ofArray(rgba));
    var config = new CookSettings(CookSettings.Usage.COLOR, CookSettings.Format.BC1,
        BlockQuality.FAST, MipSettings.Filter.BOX, MipSettings.EdgeMode.CLAMP, 0.9, true, 1);
    var texture = TextureCooker.cook(new DecodedImage(source, null), config);
    var format = texture.knownFormat().orElseThrow();
    assertEquals(VkFormat.BC1_RGBA_UNORM_BLOCK, format);
    var half = BlockDecoder.decode(format, texture.levels().get(1), 2, 1).pixels();
    assertEquals(0, half.get(ValueLayout.JAVA_BYTE, 3));
    assertEquals(255, half.get(ValueLayout.JAVA_BYTE, 7) & 255);
    var quarter = BlockDecoder.decode(format, texture.levels().get(2), 1, 1).pixels();
    assertEquals(0, quarter.get(ValueLayout.JAVA_BYTE, 3));
  }

  @Test void scalarAndRgQuantizationUsesTheFirstChannelsAndSignedTies() {
    try (var arena = Arena.ofConfined()) {
      var pixels = arena.allocate(80, 4);
      for (int i = 0; i < 5; i++) {
        pixels.set(Q24, 16L * i, i * UNIT / 4);
        pixels.set(Q24, 16L * i + 4, UNIT - i * UNIT / 4);
      }
      var image = new Image(5, 1, PixelFormat.RGBA32_Q24, ColorSpace.LINEAR, 80, pixels);
      var chain = new MipChain(List.of(image), arena);
      for (var format : List.of(PixelFormat.R8_UNORM, PixelFormat.R8_SNORM, PixelFormat.RG8_UNORM, PixelFormat.RG8_SNORM)) {
        var out = Quantize.to8(chain, format, ColorSpace.LINEAR).levels().getFirst();
        int[] codes = format.isSigned() ? new int[]{-127, -64, 0, 64, 127} : new int[]{0, 64, 128, 191, 255};
        for (int i = 0; i < 5; i++) {
          assertEquals((byte) codes[i], out.pixels().get(ValueLayout.JAVA_BYTE, i * format.channels()));
          if (format.channels() == 2) assertEquals((byte) codes[4 - i], out.pixels().get(ValueLayout.JAVA_BYTE, 2 * i + 1));
        }
        assertThrows(IllegalArgumentException.class, () -> Quantize.to8(chain, format, ColorSpace.SRGB));
      }
    }
  }

  private static CookSettings settings(CookSettings.Usage usage, CookSettings.Format format, double threshold) {
    return new CookSettings(usage, format, BlockQuality.FAST, MipSettings.Filter.BOX,
        MipSettings.EdgeMode.CLAMP, threshold, false, 1);
  }
}
