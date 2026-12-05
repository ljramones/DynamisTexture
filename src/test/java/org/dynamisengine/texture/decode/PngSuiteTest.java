package org.dynamisengine.texture.decode;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.nio.file.Files;
import java.util.*;
import javax.imageio.ImageIO;
import org.dynamisengine.texture.image.*;
import org.dynamisengine.texture.testing.PngChunkWriter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class PngSuiteTest {
  @Test void fixtureManifestMatchesDistributedBytes() throws Exception {
    for (String row : Files.readAllLines(PngReference.ROOT.resolve("README.md"))) {
      if (!row.startsWith("| `")) { continue; }
      String[] fields = row.split("`");
      assertEquals(fields[3], PngReference.hash(Files.readAllBytes(PngReference.ROOT.resolve(fields[1]))),
          fields[1]);
    }
  }

  static List<Path> validFiles() throws Exception {
    return PngReference.files(false);
  }

  private static Map<String, String> expectedHashes;

  @BeforeAll static void loadGoldens() throws Exception {
    var hashes = new TreeMap<String, String>();
    for (String line : Files.readAllLines(PngReference.ROOT.resolve("pngsuite-expected.tsv"))) {
      String[] fields = line.split("\t");
      assertNull(hashes.put(fields[0], fields[1]));
    }
    expectedHashes = Map.copyOf(hashes);
  }

  @Test void goldenFileSetMatchesCorpus() throws Exception {
    var files = validFiles();
    assertEquals(162, files.size());
    assertEquals(expectedHashes.keySet(), files.stream().map(p -> p.getFileName().toString())
        .collect(java.util.stream.Collectors.toSet()));
  }

  @ParameterizedTest(name = "pixels {0}")
  @MethodSource("validFiles")
  void validPixelsMatchIndependentRgba16AndGoldens(Path file) throws Exception {
    String name = file.getFileName().toString();
    var decoded = ImageDecoders.decode(file, PngReference.LINEAR);
    var image = decoded.image();
    byte[] imageIo = PngReference.canonical(ImageIO.read(file.toFile()));
    // tbbn0g04.png: raw gray key 15; PNG Third Edition #11tRNS. See the
    // hand-derived nibble and alpha expectation in PngReference.expected.
    byte[] expected = PngReference.expected(file, imageIo);
    assertArrayEquals(expected, PngReference.canonical(image), name);
    assertEquals(expectedHashes.get(name), PngReference.hash(expected), name);
    assertEquals(ColorSpace.LINEAR, image.colorSpace());
    var chunks = PngChunkWriter.chunks(Files.readAllBytes(file));
    byte[] header = chunks.getFirst().data();
    int type = header[9];
    boolean alpha = type == 4 || type == 6 || chunks.stream().anyMatch(c -> c.type().equals("tRNS"));
    assertEquals(alpha ? 4 : type == 0 ? 1 : 3, image.format().channels(), name);
    assertEquals(header[8] == 16 ? 2 : 1, image.format().bytesPerChannel(), name);
    assertEquals((long) image.width() * image.format().bytesPerPixel(), image.rowStride(), name);
  }

  @ParameterizedTest(name = "gamma {0}")
  @MethodSource("validFiles")
  void validDefaultsAndGammaResolveAsDeclared(Path file) throws Exception {
    String name = file.getFileName().toString();
    if (name.matches("g(03|05|07|25).*")) {
      var ex = assertThrows(TextureFormatException.class,
          () -> ImageDecoders.decode(file, DecodeOptions.defaults()), name);
      assertEquals(TextureFormatException.Reason.UNSUPPORTED, ex.reason(), name);
      assertTrue(ex.getMessage().contains("declared colour space"), name);
    } else {
      var image = ImageDecoders.decode(file, DecodeOptions.defaults());
      if (name.startsWith("g04") || name.startsWith("g10")) {
        assertEquals(name.startsWith("g04") ? ColorSpace.SRGB : ColorSpace.LINEAR, image.image().colorSpace());
        assertEquals(ImageMetadata.Source.GAMMA, image.metadata().source());
      }
    }
  }

  @Test void rejectsEveryCorruptFileWithSourceContext() throws Exception {
    var corrupt = PngReference.files(true);
    assertEquals(14, corrupt.size());
    for (var file : corrupt) {
      var ex = assertThrows(TextureFormatException.class,
          () -> ImageDecoders.decode(file, DecodeOptions.defaults()), file.toString());
      assertEquals(file.toString(), ex.source());
    }
  }
}
