package org.dynamisengine.texture.decode;

import static org.junit.jupiter.api.Assertions.*;
import static org.dynamisengine.texture.decode.PngDecoderTest.*;
import static org.dynamisengine.texture.testing.PngChunkWriter.*;

import java.lang.foreign.Arena;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Optional;
import org.dynamisengine.texture.image.*;
import org.dynamisengine.texture.testing.IccFixtures;
import org.junit.jupiter.api.Test;

class PngColourTest {
  static Chunk gamma(int code) { return new Chunk("gAMA", ByteBuffer.allocate(4).putInt(code).array()); }
  static Chunk cicp(int primaries, int transfer, int matrix, int range) {
    return new Chunk("cICP", new byte[] {(byte) primaries,(byte) transfer,(byte) matrix,(byte) range});
  }
  private static final Chunk SRGB = new Chunk("sRGB", new byte[] {0});
  @Test void resolvesCodePointsGammaChromaticitiesAndPrecedence() throws Exception {
    assertEquals(ImageMetadata.Source.UNTAGGED, read(gray()).metadata().source());
    assertEquals(ColorSpace.SRGB, read(gray()).image().colorSpace());
    assertEquals(ImageMetadata.Source.SRGB_CHUNK, read(gray(SRGB)).metadata().source());
    assertEquals(ColorSpace.SRGB, read(gray(cicp(1,13,0,1))).image().colorSpace());
    assertEquals(ColorSpace.LINEAR, read(gray(gamma(45455), SRGB, cicp(1,8,0,1))).image().colorSpace());
    for (Chunk unknown : new Chunk[] {cicp(2,13,0,1),cicp(1,16,0,1),cicp(1,13,1,1),cicp(1,13,0,0)}) {
      failure(gray(SRGB, unknown), TextureFormatException.Reason.UNSUPPORTED);
    }
    var xy = ByteBuffer.allocate(32);
    for (int v : new int[] {31270,32900,64000,33000,30000,60000,15000,6000}) { xy.putInt(v); }
    Chunk chrm = new Chunk("cHRM", xy.array());
    assertEquals(ColorSpace.SRGB, read(gray(chrm, gamma(45455))).image().colorSpace());
    assertEquals(ColorSpace.LINEAR, read(gray(gamma(100000), chrm)).image().colorSpace());
    xy.putInt(0, 40000);
    failure(gray(gamma(100000), chrm), TextureFormatException.Reason.UNSUPPORTED);
    assertEquals(ColorSpace.SRGB, read(gray(gamma(100000), chrm, SRGB)).image().colorSpace());
    var override = decode(gray(gamma(45455)), PngReference.LINEAR);
    assertEquals(ColorSpace.LINEAR, override.image().colorSpace());
    assertEquals(Optional.of(ColorSpace.SRGB), override.metadata().declaredColorSpace());
    assertEquals(ImageMetadata.Source.GAMMA, override.metadata().declaredSource());
    assertEquals(ImageMetadata.Source.OVERRIDE, override.metadata().source());
    assertEquals(.45455, override.metadata().gamma().getAsDouble());
  }

  @Test void ignoresMisplacedAndRepeatedColourDeclarations() throws Exception {
    var late = chunks(gray());
    late.add(late.size() - 1, gamma(100000));
    var untagged = read(write(late));
    assertEquals(ImageMetadata.Source.UNTAGGED, untagged.metadata().source());
    assertEquals(ColorSpace.SRGB, untagged.image().colorSpace());
    assertEquals(ColorSpace.LINEAR, read(gray(gamma(100000), gamma(45455))).image().colorSpace());
    assertEquals(ColorSpace.LINEAR, read(gray(gamma(100000), gamma(0))).image().colorSpace());
    var indexed = write(java.util.List.of(new Chunk("IHDR", header(1, 1, 8, 3, 0)),
        new Chunk("PLTE", new byte[3]), SRGB, new Chunk("IDAT", zip(new byte[] {0, 0})),
        new Chunk("IEND", new byte[0])));
    assertEquals(ImageMetadata.Source.UNTAGGED, read(indexed).metadata().source());
  }

  @Test void overrideToleratesUnreadableDeclarationsButPreservesIntegrityLimits() throws Exception {
    byte[] badTable = IccFixtures.profile(false, false, "para");
    ByteBuffer.wrap(badTable).putInt(136, badTable.length + 8);
    for (var icc : new Chunk[] {new Chunk("iCCP", new byte[] {65, 0, 0, 1}),
        IccFixtures.chunk(new byte[132]), IccFixtures.chunk(badTable)}) {
      var png = rgb(icc);
      failure(png, TextureFormatException.Reason.MALFORMED);
      var decoded = decode(png, PngReference.LINEAR);
      assertEquals(ColorSpace.LINEAR, decoded.image().colorSpace());
      assertEquals(ImageMetadata.Source.ICC, decoded.metadata().declaredSource());
      assertEquals(Optional.empty(), decoded.metadata().declaredColorSpace());
      assertEquals(Optional.empty(), decoded.metadata().iccDescription());
    }
    for (String tag : new String[] {"gAMA", "sRGB", "cICP", "cHRM", "iCCP"}) {
      byte[] malformed = rgb(new Chunk(tag, new byte[0]));
      failure(malformed, TextureFormatException.Reason.MALFORMED);
      assertTrue(decode(malformed, PngReference.LINEAR).metadata().declaredColorSpace().isEmpty());
    }
    var bounded = new DecodeOptions(new DecodeLimits(8, 8, 64, 256, 128, 1024),
        Optional.of(ColorSpace.LINEAR), Arena.ofAuto());
    var error = assertThrows(TextureFormatException.class,
        () -> decode(rgb(IccFixtures.chunk(new byte[1024])), bounded));
    assertEquals(TextureFormatException.Reason.LIMIT_EXCEEDED, error.reason());
    byte[] crc = rgb(gamma(0));
    crc[crc.length - 1] ^= 1;
    assertEquals(TextureFormatException.Reason.MALFORMED, assertThrows(TextureFormatException.class,
        () -> decode(crc, PngReference.LINEAR)).reason());
  }

  @Test void classifiesGeneratedAndCc0ProfilesAndCapsMetadata() throws Exception {
    for (boolean grayProfile : new boolean[] {true, false}) {
      for (String curve : new String[] {"para", "table", "linear"}) {
        var icc = IccFixtures.chunk(IccFixtures.profile(false, grayProfile, curve));
        var decoded = read(grayProfile ? gray(gamma(30000), SRGB, icc) : rgb(gamma(30000), SRGB, icc));
        assertEquals(curve.equals("linear") ? ColorSpace.LINEAR : ColorSpace.SRGB,
            decoded.image().colorSpace(), curve);
        assertEquals(ImageMetadata.Source.ICC, decoded.metadata().source());
      }
    }
    var adobe = IccFixtures.chunk(IccFixtures.profile(true, false, "adobe"));
    failure(rgb(adobe), TextureFormatException.Reason.UNSUPPORTED);
    assertEquals(ColorSpace.LINEAR, read(rgb(cicp(1,8,0,1), adobe)).image().colorSpace());
    assertEquals(ImageMetadata.Source.ICC, decode(rgb(adobe), PngReference.LINEAR).metadata().declaredSource());
    var real = IccFixtures.chunk(Files.readAllBytes(PngReference.ROOT.resolve("icc/sRGB-v4.icc")));
    var image = read(rgb(real));
    assertEquals(ColorSpace.SRGB, image.image().colorSpace());
    assertEquals(Optional.of("sRGB"), image.metadata().iccDescription());
    var forced = decode(rgb(real), PngReference.LINEAR);
    assertEquals(ColorSpace.LINEAR, forced.image().colorSpace());
    assertEquals(Optional.of(ColorSpace.SRGB), forced.metadata().declaredColorSpace());
    assertEquals(Optional.of("sRGB"), forced.metadata().iccDescription());
    var options = new DecodeOptions(new DecodeLimits(10, 10, 100, 1000, 512, 10000),
        Optional.empty(), Arena.ofAuto());
    var large = IccFixtures.chunk(new byte[65536]);
    var error = assertThrows(TextureFormatException.class, () -> decode(gray(large), options));
    assertEquals(TextureFormatException.Reason.LIMIT_EXCEEDED, error.reason());
  }
}
