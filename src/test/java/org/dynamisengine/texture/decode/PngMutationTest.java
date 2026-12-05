package org.dynamisengine.texture.decode;

import static org.junit.jupiter.api.Assertions.*;
import static org.dynamisengine.texture.testing.PngChunkWriter.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;
import java.util.zip.InflaterInputStream;
import org.dynamisengine.texture.image.*;
import org.dynamisengine.texture.testing.IccFixtures;
import org.junit.jupiter.api.Test;

class PngMutationTest {
  private static void check(byte[] bytes, DecodeOptions options) throws Exception {
    try {
      var result = ImageDecoders.decode(ByteBuffer.wrap(bytes), "mutation.png", options);
      assertTrue(result.image().width() > 0 && result.image().height() > 0);
    } catch (TextureFormatException e) {
      assertEquals("mutation.png", e.source());
    }
  }

  @Test void tenThousandStructuredPngMutations() {
    assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
      var corpus = new ArrayList<List<Chunk>>();
      for (var file : PngReference.files(false)) { corpus.add(chunks(Files.readAllBytes(file))); }
      Random random = new Random(42);
      for (int i = 0; i < 10000; i++) {
        var list = new ArrayList<>(corpus.get(i % corpus.size()));
        int index = random.nextInt(list.size());
        var selected = list.get(index);
        byte[] bytes;
        switch (i % 7) {
          case 0 -> {
            byte[] data = selected.data().clone();
            if (data.length > 0) { data[random.nextInt(data.length)] ^= (byte) (1 << random.nextInt(8)); }
            list.set(index, new Chunk(selected.type(), data));
          }
          case 1 -> Collections.swap(list, index, random.nextInt(list.size()));
          case 2 -> list.add(index, selected);
          case 3 -> list.set(index, new Chunk(selected.type(),
              Arrays.copyOf(selected.data(), random.nextInt(selected.data().length + 16))));
          case 4 -> list.remove(index);
          case 5 -> {
            // Preserve both checksums to exercise filters, pass geometry, palettes and samples.
            var compressed = new ByteArrayOutputStream();
            list.stream().filter(c -> c.type().equals("IDAT")).forEach(c -> compressed.writeBytes(c.data()));
            byte[] rows;
            try (var input = new InflaterInputStream(new ByteArrayInputStream(compressed.toByteArray()))) {
              rows = input.readAllBytes();
            }
            rows[random.nextInt(rows.length)] ^= (byte) (1 + random.nextInt(255));
            int first = 0;
            while (!list.get(first).type().equals("IDAT")) { first++; }
            list.removeIf(c -> c.type().equals("IDAT"));
            list.add(first, new Chunk("IDAT", zip(rows)));
          }
          default -> { /* Truncate the serialized file below. */ }
        }
        bytes = write(list);
        if (i % 7 == 6) { bytes = Arrays.copyOf(bytes, random.nextInt(bytes.length)); }
        try (var arena = Arena.ofConfined()) {
          var limits = new DecodeLimits(1024, 1024, 65536, 524288, 65536, 1048576);
          check(bytes, new DecodeOptions(limits, Optional.empty(), arena));
        }
      }
    });
  }

  @Test void tenThousandStructuredIccMutations() {
    assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
      var profiles = List.of(IccFixtures.profile(false, false, "para"),
          IccFixtures.profile(false, false, "table"), IccFixtures.profile(false, true, "linear"),
          Files.readAllBytes(PngReference.ROOT.resolve("icc/sRGB-v4.icc")));
      var random = new Random(42);
      for (int i = 0; i < 10000; i++) {
        byte[] profile = profiles.get(i % profiles.size()).clone();
        var b = ByteBuffer.wrap(profile);
        int tags = b.getInt(128);
        int tag = 132 + 12 * random.nextInt(tags);
        switch (i % 7) {
          case 0 -> b.putInt(tag + 4, random.nextInt());
          case 1 -> b.putInt(tag + 8, random.nextInt());
          case 2 -> b.putInt(128, random.nextInt());
          case 3 -> { // Duplicate or reorder table entries.
            int other = 132 + 12 * random.nextInt(tags);
            System.arraycopy(profile, other, profile, tag, 12);
          }
          case 4 -> {
            profile = Arrays.copyOf(profile, random.nextInt(4, profile.length));
            ByteBuffer.wrap(profile).putInt(0, profile.length);
          }
          default -> {
            int at = b.getInt(tag + 4) + random.nextInt(b.getInt(tag + 8));
            profile[at] ^= (byte) (1 + random.nextInt(255));
          }
        }
        try (var arena = Arena.ofConfined()) {
          check(gray(IccFixtures.chunk(profile)), new DecodeOptions(DecodeLimits.DEFAULT,
              Optional.empty(), arena));
        }
      }
    });
  }
}
