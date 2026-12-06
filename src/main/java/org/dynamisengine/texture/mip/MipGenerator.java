package org.dynamisengine.texture.mip;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SegmentAllocator;
import java.util.ArrayList;
import java.util.concurrent.ForkJoinPool;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.PixelFormat;

/** Builds reproducible linear UNORM16 levels using the CPU reference plan for GPU-2. */
public final class MipGenerator {
  private MipGenerator() {}

  /** Builds the integer tables for CPU or GPU-2 execution.
   *
   * @param width source width
   * @param height source height
   * @param format source pixel format
   * @param space source colour space
   * @param settings filter and material policy
   * @return immutable plan in descending level order
   */
  public static MipPlan plan(int width, int height, PixelFormat format, ColorSpace space,
      MipSettings settings) {
    return MipPlan.build(width, height, format, space, settings);
  }

  /** Builds levels with automatic storage lifetime.
   *
   * @param image source image
   * @param settings filter and material policy
   * @return levels in descending resolution
   */
  public static MipChain generate(Image image, MipSettings settings) {
    return generate(image, settings, Arena.ofAuto());
  }

  /** Builds a full chain, allocating every returned level on the calling thread.
   *
   * @param image source image
   * @param settings filter and material policy
   * @param allocator storage for all returned levels
   * @return linear RGBA16_UNORM levels with straight alpha
   */
  public static MipChain generate(Image image, MipSettings settings, SegmentAllocator allocator) {
    var plan = plan(image.width(), image.height(), image.format(), image.colorSpace(), settings);
    int workers = Math.min(settings.parallelism(), Runtime.getRuntime().availableProcessors());
    try (Arena shared = Arena.ofShared();
        ForkJoinPool pool = workers > 1 ? new ForkJoinPool(workers) : null) {
      var levels = new ArrayList<Image>();
      var base = baseLevel(image, settings, allocator);
      levels.add(base);
      long baseSize = (long) base.width() * base.height();
      long hits = plan.threshold() < 0 ? 0
          : IntegerCoverage.baseHits(base.pixels(), plan.threshold());
      MemorySegment previous = base.pixels();
      if (pool != null && plan.levels().size() > 1) {
        previous = shared.allocate(previous.byteSize(), 2);
        previous.copyFrom(base.pixels());
      }
      boolean weighted = settings.alphaWeighted() && image.format().hasAlpha()
          && !settings.normalMap();
      for (int i = 1; i < plan.levels().size(); i++) {
        var shape = plan.levels().get(i);
        var source = plan.levels().get(i - 1);
        long size = size(shape.width(), shape.height());
        var raw = shared.allocate(size, 2);
        downsample(previous, source, shape, raw, weighted, settings.normalMap(), pool);
        var output = allocator.allocate(size, 2);
        output.copyFrom(raw);
        if (plan.threshold() >= 0) {
          IntegerCoverage.preserve(output, plan.threshold(), hits, baseSize);
        }
        levels.add(level(shape.width(), shape.height(), output));
        previous = raw;
      }
      return new MipChain(levels, allocator);
    }
  }

  /** Converts level zero and applies the material's normal-map policy.
   *
   * @param image source image
   * @param settings material policy
   * @param allocator storage for the result
   * @return full-resolution linear RGBA16_UNORM level
   */
  public static Image baseLevel(Image image, MipSettings settings, SegmentAllocator allocator) {
    var pixels = allocator.allocate(size(image.width(), image.height()), 2);
    IntegerPixels.expand(image, pixels, settings.normalMap());
    return level(image.width(), image.height(), pixels);
  }

  private static long size(int w, int h) {
    return Math.multiplyExact((long) w * h, 8);
  }

  private static Image level(int w, int h, MemorySegment pixels) {
    return new Image(w, h, PixelFormat.RGBA16_UNORM, ColorSpace.LINEAR, w * 8L, pixels);
  }

  private static void downsample(MemorySegment src, MipPlan.Level source, MipPlan.Level dest,
      MemorySegment output, boolean weighted, boolean normal, ForkJoinPool pool) {
    try (Arena scratch = Arena.ofShared()) {
      long count = (long) dest.width() * source.height();
      var straight = scratch.allocate(Math.multiplyExact(count, weighted ? 20 : 16), 4);
      var products = weighted ? scratch.allocate(Math.multiplyExact(count, 24), 8) : null;
      rows(source.height(), pool,
          y -> IntegerFilter.horizontal(src, source.width(), dest, y, straight, products));
      rows(dest.height(), pool,
          y -> IntegerFilter.vertical(output, dest, y, straight, products, normal));
    }
  }

  private static void rows(int count, ForkJoinPool pool, IntConsumer row) {
    if (pool == null || count < 8) {
      IntStream.range(0, count).forEach(row);
    } else {
      pool.submit(() -> IntStream.range(0, count).parallel().forEach(row)).join();
    }
  }
}
