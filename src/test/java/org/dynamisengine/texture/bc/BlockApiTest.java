package org.dynamisengine.texture.bc;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.MemorySegment;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.junit.jupiter.api.Test;

class BlockApiTest {
  @Test void everyFormatLayoutTransferAndPolicyMapsToTheVulkanTable() {
    for (var family : BlockFormat.values()) {
      for (var layout : PixelFormat.values()) {
        for (var space : ColorSpace.values()) {
          for (var policy : AlphaPolicy.values()) {
            var image = new Image(1, 1, layout, space, layout.bytesPerPixel(),
                MemorySegment.ofArray(new byte[layout.bytesPerPixel()]));
            int srgb = space == ColorSpace.SRGB ? 1 : 0;
            int vk = switch (family) {
              case BC1 -> layout == PixelFormat.RGBA8_UNORM ? (policy == AlphaPolicy.NONE ? 131 : 133) + srgb : 0;
              case BC2 -> layout == PixelFormat.RGBA8_UNORM ? 135 + srgb : 0;
              case BC3 -> layout == PixelFormat.RGBA8_UNORM ? 137 + srgb : 0;
              case BC4 -> srgb != 0 ? 0 : switch (layout) {
                case R8_UNORM -> 139;
                case R8_SNORM -> 140;
                default -> 0;
              };
              case BC5 -> srgb != 0 ? 0 : switch (layout) {
                case RG8_UNORM -> 141;
                case RG8_SNORM -> 142;
                default -> 0;
              };
              case BC6H_UFLOAT -> layout == PixelFormat.RGBA16_SFLOAT && srgb == 0 ? 143 : 0;
              case BC6H_SFLOAT -> layout == PixelFormat.RGBA16_SFLOAT && srgb == 0 ? 144 : 0;
              case BC7 -> layout == PixelFormat.RGBA8_UNORM ? 145 + srgb : 0;
            };
            if (vk != 0) {
              assertEquals(vk, BlockEncoder.vkFormat(family, image, policy).value());
            } else {
              var error = assertThrows(IllegalArgumentException.class, () -> BlockEncoder.vkFormat(family, image, policy));
              assertTrue(error.getMessage().contains(family.name()));
            }
          }
        }
      }
    }
    assertEquals(new BlockSettings(BlockQuality.BALANCED, AlphaPolicy.PRESERVE,
        Runtime.getRuntime().availableProcessors()), BlockSettings.defaults());
  }
}
