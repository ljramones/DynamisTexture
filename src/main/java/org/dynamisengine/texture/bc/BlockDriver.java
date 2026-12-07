package org.dynamisengine.texture.bc;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.dynamisengine.texture.image.Image;

/** Traversal, partial-block masks and worker-local encoder state. */
final class BlockDriver {
  private static final ValueLayout.OfShort HALF =
      ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

  interface Worker {
    void encode(int[][] pixels, int mask, MemorySegment output, long offset);
  }

  private BlockDriver() {}

  static MemorySegment encode(Image image, int blockBytes, int parallelism,
      Supplier<Worker> newWorker) {
    int columns = Math.ceilDiv(image.width(), 4);
    int rows = Math.ceilDiv(image.height(), 4);
    long size = Math.multiplyExact((long) columns * rows, blockBytes);
    var output = Arena.ofAuto().allocate(size, blockBytes);
    int workers = Math.min(rows, Math.min(parallelism,
        Runtime.getRuntime().availableProcessors()));
    if (workers == 1) {
      encodeRows(image, newWorker.get(), blockBytes, output, 0, rows, columns);
    } else {
      try (var pool = new ForkJoinPool(workers); var shared = Arena.ofShared()) {
        // Copy active row bytes only when workers cannot access the caller's segment.
        boolean accessible = pool.submit(() -> image.pixels().isAccessibleBy(
            Thread.currentThread())).join();
        Image input = accessible ? image : share(image, shared);
        pool.submit(() -> IntStream.range(0, workers).parallel().forEach(worker ->
            encodeRows(input, newWorker.get(), blockBytes, output,
                (int) ((long) rows * worker / workers),
                (int) ((long) rows * (worker + 1) / workers), columns))).join();
      }
    }
    return output.asReadOnly();
  }

  private static Image share(Image image, Arena arena) {
    long stride = (long) image.width() * image.format().bytesPerPixel();
    var pixels = arena.allocate(Math.multiplyExact(stride, image.height()), 4);
    for (int y = 0; y < image.height(); y++) {
      MemorySegment.copy(image.pixels(), image.rowStride() * y, pixels, stride * y, stride);
    }
    return new Image(image.width(), image.height(), image.format(), image.colorSpace(),
        stride, pixels);
  }

  private static void encodeRows(Image image, Worker worker, int blockBytes, MemorySegment output,
      int first, int end, int columns) {
    int channels = image.format().channels();
    int pixelBytes = image.format().bytesPerPixel();
    int[][] samples = new int[16][channels];
    for (int by = first; by < end; by++) {
      for (int bx = 0; bx < columns; bx++) {
        int mask = 0;
        for (int y = 0; y < 4 && 4L * by + y < image.height(); y++) {
          long row = (4L * by + y) * image.rowStride() + 4L * pixelBytes * bx;
          for (int x = 0; x < 4 && 4L * bx + x < image.width(); x++) {
            int i = 4 * y + x;
            mask |= 1 << i;
            for (int c = 0; c < channels; c++) {
              long pixel = row + (long) pixelBytes * x;
              if (image.format().isFloat()) {
                short half = image.pixels().get(HALF, pixel + 2L * c);
                samples[i][c] = half < 0 ? -(half & 0x7fff) : half;
              } else {
                byte code = image.pixels().get(ValueLayout.JAVA_BYTE, pixel + c);
                samples[i][c] = image.format().isSigned() ? code : Byte.toUnsignedInt(code);
              }
            }
          }
        }
        worker.encode(samples, mask, output, ((long) by * columns + bx) * blockBytes);
      }
    }
  }
}
