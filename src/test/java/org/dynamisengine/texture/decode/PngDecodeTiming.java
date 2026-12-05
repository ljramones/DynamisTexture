package org.dynamisengine.texture.decode;

import java.io.ByteArrayInputStream;
import java.lang.foreign.Arena;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.dynamisengine.texture.image.*;

/** Run with the DynamisGPU machine-wide benchmark wrapper on the shared host. */
public final class PngDecodeTiming {
  private static volatile long consumed;
  public static void main(String[] args) throws Exception {
    List<byte[]> files = new ArrayList<>();
    long pixels = 0;
    for (var path : PngReference.files(false)) {
      byte[] file = Files.readAllBytes(path);
      files.add(file);
      ByteBuffer header = ByteBuffer.wrap(file);
      pixels += (long) header.getInt(16) * header.getInt(20);
    }
    System.out.printf(Locale.ROOT, "%d valid fixtures, %d pixels/pass, %s %s, %s %s%n",
        files.size(), pixels, System.getProperty("java.vendor"), System.getProperty("java.version"),
        System.getProperty("os.name"), System.getProperty("os.arch"));
    for (boolean imageIo : new boolean[] {false, true}) {
      long[] times = new long[7];
      for (int run = -3; run < 7; run++) {
        long count = 0;
        long start = System.nanoTime();
        for (byte[] file : files) {
          if (imageIo) {
            try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
              // ImageIO.read(ImageInputStream) closes its stream on success. Use the reader directly.
              var reader = ImageIO.getImageReaders(stream).next();
              try {
                reader.setInput(stream);
                var img = reader.read(0);
                count += (long) img.getWidth() * img.getHeight();
              } finally { reader.dispose(); }
            }
          } else {
            try (var arena = Arena.ofConfined()) {
              var options = new DecodeOptions(DecodeLimits.DEFAULT, Optional.of(ColorSpace.LINEAR), arena);
              var img = ImageDecoders.decode(ByteBuffer.wrap(file), "memory", options).image();
              count += (long) img.width() * img.height();
            }
          }
        }
        long elapsed = System.nanoTime() - start;
        consumed = count;
        if (count != pixels) { throw new AssertionError(count); }
        if (run >= 0) { times[run] = elapsed; }
      }
      Arrays.sort(times);
      System.out.printf(Locale.ROOT, "%s: %.3f MPix/s (median %.3f ms)%n",
          imageIo ? "ImageIO" : "DynamisTexture", pixels * 1000.0 / times[3], times[3] / 1e6);
    }
  }
}
