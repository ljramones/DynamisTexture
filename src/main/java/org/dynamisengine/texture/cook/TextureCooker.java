package org.dynamisengine.texture.cook;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import org.dynamisengine.texture.bc.AlphaPolicy;
import org.dynamisengine.texture.bc.BlockEncoder;
import org.dynamisengine.texture.bc.BlockFormat;
import org.dynamisengine.texture.bc.BlockSettings;
import org.dynamisengine.texture.decode.DecodeOptions;
import org.dynamisengine.texture.decode.DecodedImage;
import org.dynamisengine.texture.decode.ImageDecoders;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.DecodeLimits;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.ktx2.Ktx2Texture;
import org.dynamisengine.texture.ktx2.Ktx2Writer;
import org.dynamisengine.texture.ktx2.VkFormat;
import org.dynamisengine.texture.mip.MipChain;
import org.dynamisengine.texture.mip.MipGenerator;
import org.dynamisengine.texture.mip.MipSettings;
import org.dynamisengine.texture.mip.Quantize;

/** Deterministically cooks PNG samples to a single 2D texture. */
public final class TextureCooker {
  /** Version of the cooked-byte contract. */
  public static final int COOK_VERSION = 2;

  private TextureCooker() {}

  /** Applies the material policy, downsamples and encodes all requested levels.
   *
   * @param decoded source pixels and colour interpretation
   * @param settings material, output and execution settings
   * @return KTX2-ready levels with automatically managed lifetime
   */
  public static Ktx2Texture cook(DecodedImage decoded, CookSettings settings) {
    Image source = decoded.image();
    Image image = settings.dataChannels() ? source.withColorSpace(ColorSpace.LINEAR) : source;
    var threshold = settings.usage() == CookSettings.Usage.COLOR_CUTOUT
        ? OptionalDouble.of(settings.alphaThreshold()) : OptionalDouble.empty();
    var mips = new MipSettings(settings.filter(), settings.edgeMode(), !settings.dataChannels(),
        threshold, settings.usage() == CookSettings.Usage.NORMAL, settings.parallelism());
    boolean bc7 = settings.format() == CookSettings.Format.BC7;
    try (Arena scratch = Arena.ofConfined()) {
      var working = settings.mipmaps() ? MipGenerator.generate(image, mips, scratch)
          : new MipChain(List.of(MipGenerator.baseLevel(image, mips, scratch)), scratch);
      var target = new MipChain(working.levels(), bc7 ? scratch : Arena.ofAuto());
      var quantized = Quantize.toRgba8(target, image.colorSpace());
      var alpha = source.format().hasAlpha() ? AlphaPolicy.PRESERVE
          : AlphaPolicy.NONE;
      var search = new BlockSettings(settings.bc7Quality(), alpha, settings.parallelism());
      List<MemorySegment> levels = quantized.levels().stream()
          .map(level -> bc7 ? BlockEncoder.encode(level, BlockFormat.BC7, search) : level.pixels())
          .toList();
      var format = bc7
          ? BlockEncoder.vkFormat(BlockFormat.BC7, quantized.levels().getFirst(), alpha)
          : (image.colorSpace() == ColorSpace.SRGB
              ? VkFormat.R8G8B8A8_SRGB : VkFormat.R8G8B8A8_UNORM);
      var writer = ("DynamisTexture cook " + COOK_VERSION + "\0").getBytes(StandardCharsets.UTF_8);
      return new Ktx2Texture(format.value(), image.width(), image.height(), levels,
          Map.of("KTXwriter", writer));
    }
  }

  /** Decodes a PNG and atomically writes its cooked KTX2 container.
   *
   * @param input source PNG path
   * @param output destination KTX2 path
   * @param settings material and output settings
   * @throws IOException if decoding or writing fails
   */
  public static void cookFile(Path input, Path output, CookSettings settings) throws IOException {
    try (Arena arena = Arena.ofConfined()) {
      Optional<ColorSpace> space = settings.dataChannels()
          ? Optional.of(ColorSpace.LINEAR) : Optional.empty();
      var options = new DecodeOptions(DecodeLimits.DEFAULT, space, arena);
      var decoded = ImageDecoders.decode(input, options);
      Ktx2Writer.write(cook(decoded, settings), output);
    }
  }
}
