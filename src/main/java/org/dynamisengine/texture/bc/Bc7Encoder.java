package org.dynamisengine.texture.bc;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.concurrent.ForkJoinPool;
import java.util.stream.IntStream;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;
import org.dynamisengine.texture.ktx2.VkFormat;

/** Encodes independent 4 by 4 blocks using squared error on stored RGBA codes. */
public final class Bc7Encoder {
  private Bc7Encoder() {}

  /** Selects the Vulkan format that preserves the stored transfer function.
   *
   * @param space input transfer function
   * @return corresponding compressed format
   */
  public static VkFormat format(ColorSpace space) {
    return switch (space) {
      case SRGB -> VkFormat.BC7_SRGB_BLOCK;
      case LINEAR -> VkFormat.BC7_UNORM_BLOCK;
    };
  }

  /** Encodes an RGBA8 image. Only in-bounds texels contribute to the fit.
   *
   * @param image source samples in their stored colour space
   * @param settings search and worker budget
   * @return read-only row-major 16-byte blocks
   */
  public static MemorySegment encode(Image image, Bc7Settings settings) {
    if (image.format() != PixelFormat.RGBA8_UNORM) {
      throw new IllegalArgumentException("BC7 requires RGBA8_UNORM");
    }
    int columns = Math.ceilDiv(image.width(), 4);
    int rows = Math.ceilDiv(image.height(), 4);
    var output = Arena.ofAuto().allocate(Math.multiplyExact(16L * columns, rows), 16);
    int workers = Math.min(rows, Math.min(settings.parallelism(),
        Runtime.getRuntime().availableProcessors()));
    if (workers == 1) {
      encodeRows(image, settings.quality(), output, 0, rows, columns);
    } else {
      try (var pool = new ForkJoinPool(workers); var shared = Arena.ofShared()) {
        // Copy active row bytes only when workers cannot access the caller's segment.
        boolean accessible = pool.submit(() -> image.pixels().isAccessibleBy(
            Thread.currentThread())).join();
        Image input = accessible ? image : share(image, shared);
        pool.submit(() -> IntStream.range(0, workers).parallel().forEach(worker ->
            encodeRows(input, settings.quality(), output, (int) ((long) rows * worker / workers),
                (int) ((long) rows * (worker + 1) / workers), columns))).join();
      }
    }
    return output.asReadOnly();
  }

  private static Image share(Image image, Arena arena) {
    long stride = image.width() * 4L;
    var pixels = arena.allocate(Math.multiplyExact(stride, image.height()), 4);
    for (int y = 0; y < image.height(); y++) {
      MemorySegment.copy(image.pixels(), image.rowStride() * y, pixels, stride * y, stride);
    }
    return new Image(image.width(), image.height(), image.format(), image.colorSpace(),
        stride, pixels);
  }

  private static void encodeRows(Image image, Bc7Settings.Quality quality, MemorySegment output,
      int first, int end, int columns) {
    var search = new BlockSearch(quality);
    for (int by = first; by < end; by++) {
      for (int bx = 0; bx < columns; bx++) {
        int mask = 0;
        for (int y = 0; y < 4 && 4L * by + y < image.height(); y++) {
          long row = (4L * by + y) * image.rowStride() + 16L * bx;
          for (int x = 0; x < 4 && 4L * bx + x < image.width(); x++) {
            int i = 4 * y + x;
            mask |= 1 << i;
            for (int c = 0; c < 4; c++) {
              search.rgba[i][c] = Byte.toUnsignedInt(
                  image.pixels().get(ValueLayout.JAVA_BYTE, row + 4L * x + c));
            }
          }
        }
        search.encode(mask, output, ((long) by * columns + bx) * 16);
      }
    }
  }
}
