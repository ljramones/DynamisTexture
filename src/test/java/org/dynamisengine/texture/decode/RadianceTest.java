package org.dynamisengine.texture.decode;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.DecodeLimits;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.image.TextureFormatException;
import org.junit.jupiter.api.Test;

class RadianceTest {
  static final Path CROP = Path.of("src/test/resources/fixtures/hdr/kloofendal.hdr");
  private static final ValueLayout.OfFloat FLOAT = ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  private static byte[] picture(String headers, String axes, byte[] data) {
    var out = new ByteArrayOutputStream();
    out.writeBytes(("#?RGBE\n" + headers + "\n" + axes + "\n").getBytes(StandardCharsets.US_ASCII));
    out.writeBytes(data);
    return out.toByteArray();
  }

  private static byte[] words(int... values) throws IOException {
    var out = new ByteArrayOutputStream();
    var stream = new DataOutputStream(out);
    for (int value : values) stream.writeInt(value);
    return out.toByteArray();
  }

  private static DecodedImage decode(byte[] data) throws TextureFormatException {
    return ImageDecoders.decode(ByteBuffer.wrap(data), "fixture", DecodeOptions.defaults());
  }

  private static void pixel(Image img, int x, int y, int word) {
    for (int c = 0; c < 4; c++) {
      int e = word & 255;
      int m = word >>> (24 - 8 * c) & 255;
      float want = c == 3 ? 1f : e == 0 ? 0f : (float) Math.scalb(2L * m + 1.0, e - 137);
      assertEquals(Float.floatToRawIntBits(want),
          Float.floatToRawIntBits(img.pixels().get(FLOAT, img.rowStride() * y + x * 16L + c * 4)));
    }
  }

  @Test void eightAxesWithAsymmetricPixelsAndRawMetadata() throws Exception {
    String fields = "EXPOSURE=2\nEXPOSURE=0.25\nCOLORCORR=1 2 3\nPRIMARIES=1 2 3 4 5 6 7 8\n";
    for (boolean firstX : List.of(true, false)) {
      for (boolean xIncreasing : List.of(true, false)) {
        for (boolean yIncreasing : List.of(true, false)) {
          String xAxis = (xIncreasing ? "+" : "-") + "X 3", yAxis = (yIncreasing ? "-" : "+") + "Y 2";
          var out = new ByteArrayOutputStream();
          var stream = new DataOutputStream(out);
          for (int major = 0; major < (firstX ? 3 : 2); major++) {
            for (int minor = 0; minor < (firstX ? 2 : 3); minor++) {
              int x = firstX ? major : minor, y = firstX ? minor : major;
              x = xIncreasing ? x : 2 - x;
              y = yIncreasing ? y : 1 - y;
              stream.writeInt(0x80703081 + (3 * y + x) * 256);
            }
          }
          var result = decode(picture(fields, firstX ? xAxis + " " + yAxis : yAxis + " " + xAxis, out.toByteArray()));
          var img = result.image();
          assertEquals(3, img.width());
          assertEquals(2, img.height());
          assertEquals(ColorSpace.LINEAR, img.colorSpace());
          assertEquals(PixelFormat.RGBA32_SFLOAT, img.format());
          assertEquals(fields.lines().toList(), result.metadata().radianceDeclarations());
          for (int y = 0; y < 2; y++) for (int x = 0; x < 3; x++) pixel(img, x, y, 0x80703081 + (3 * y + x) * 256);
        }
      }
    }
  }

  private static byte[] newRow(int width) throws IOException {
    var out = new ByteArrayOutputStream();
    out.write(words(0x02020000 | width));
    for (int c : new int[]{255, 109, 1, 255}) {
      out.write(1);
      out.write(c);
      for (int i = 1; i < width; i += 127) {
        out.write(128 + Math.min(127, width - i));
        out.write(c);
      }
    }
    return out.toByteArray();
  }

  @Test void widthLimitsMixedScanlinesShiftedRunsAndExponentExtremes() throws Exception {
    for (int width : new int[]{1, 7, 8, 32767}) {
      var data = new ByteArrayOutputStream();
      int word = 0xff6d01ff;
      if (width >= 8) data.write(newRow(width));
      else for (int i = 0; i < width; i++) data.write(words(word));
      data.write(words(0x83413300)); // exponent zero ignores nonzero mantissas
      if (width > 1) {
        int count = width - 1;
        data.write(words(0x01010100 | (count & 255)));
        if (count > 255) data.write(words(0x01010100 | (count >>> 8)));
      }
      for (int i = 0; i < width; i++) data.write(words(0x0080ff01));
      Image img = decode(picture("FORMAT=32-bit_rle_rgbe\n", "-Y 3 +X " + width, data.toByteArray())).image();
      for (int i = 0; i < width; i++) {
        pixel(img, i, 0, word);
        pixel(img, i, 1, 0);
        pixel(img, i, 2, 0x0080ff01);
      }
    }
  }

  @Test void malformedUnsupportedAndAllocationLimits() throws Exception {
    for (byte[] broken : List.of(words(0x02020009), words(0x02020008, 0), words(0x01010102),
        words(0x30303080, 0x01010108), words(0x02020008, 0x89000000), new byte[3])) {
      failAs(picture("", "-Y 1 +X 8", broken), TextureFormatException.Reason.MALFORMED);
    }
    failAs(picture("", "+X 1 -X 1", words(42)), TextureFormatException.Reason.MALFORMED);
    failAs(picture("FORMAT=32-bit_rle_xyze\n", "-Y 1 +X 1", words(42)), TextureFormatException.Reason.UNSUPPORTED);
    failAs(picture("", "-Y 32768 +X 32768", words(42)), TextureFormatException.Reason.LIMIT_EXCEEDED);
    failAs(picture("", "-Y 1024 +X 2048", words(42)), TextureFormatException.Reason.MALFORMED);
    failAs(picture("EXPOSURE=oops\n", "-Y 1 +X 1", words(42)), TextureFormatException.Reason.MALFORMED);
  }

  private static void failAs(byte[] bytes, TextureFormatException.Reason reason) {
    var e = assertThrows(TextureFormatException.class, () -> decode(bytes));
    assertEquals(reason, e.reason());
    assertEquals("fixture", e.source());
  }

  @Test void corpusCropReencodesToIdenticalFloats() throws Exception {
    var original = ImageDecoders.decode(CROP, DecodeOptions.defaults()).image();
    var other = decode(RgbeWriter.crop(original, 0, 0, 128, 128)).image();
    assertEquals(-1, original.pixels().mismatch(other.pixels()));
  }

  @Test void tenThousandStructuredMutations() {
    assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
      var random = new Random(42);
      byte[] simple = picture("EXPOSURE=1\n", "-Y 1 +X 8", newRow(8));
      byte[] old = picture("", "-Y 1 +X 257", words(0xffffff80, 0x01010100, 0x01010101));
      byte[] crop = Files.readAllBytes(CROP);
      for (int i = 0; i < 10000; i++) {
        byte[] seed = i % 256 == 0 ? crop : i % 2 == 0 ? old : simple;
        byte[] data = seed.clone();
        int at = random.nextInt(data.length);
        switch (i % 5) {
          case 0 -> data = Arrays.copyOf(data, at);
          case 1 -> data[at] ^= (byte) (1 << random.nextInt(8));
          case 2 -> Arrays.fill(data, at, Math.min(data.length, at + 7), (byte) random.nextInt());
          case 3 -> System.arraycopy(data, 0, data, at, Math.min(at, data.length - at));
          default -> data = Arrays.copyOf(data, data.length + 4);
        }
        try (var arena = Arena.ofConfined()) {
          try {
            ImageDecoders.decode(ByteBuffer.wrap(data), "mutant",
                new DecodeOptions(DecodeLimits.DEFAULT, Optional.empty(), arena));
          } catch (TextureFormatException expected) {
            assertEquals("mutant", expected.source());
          }
        }
      }
    });
  }
}
