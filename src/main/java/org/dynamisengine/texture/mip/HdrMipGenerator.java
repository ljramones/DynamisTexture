package org.dynamisengine.texture.mip;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SegmentAllocator;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import org.dynamisengine.texture.image.ColorSpace;
import org.dynamisengine.texture.image.Image;
import org.dynamisengine.texture.image.Images;
import org.dynamisengine.texture.image.PixelFormat;

/** Separable binary32 radiance filtering in the unfolded tap order defined by the mip plan. */
public final class HdrMipGenerator {
  static final ValueLayout.OfFloat FLOAT =
      ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final double MAX_INPUT = (double) Float.MAX_VALUE * 4 / 9;

  private HdrMipGenerator() {}

  /** Generates linear HDR levels, filtering straight alpha independently.
   *
   * @param image source radiance or LDR image to linearize
   * @param settings filter, edge handling and worker count
   * @param allocator storage for all returned levels
   * @return full chain of tightly packed linear RGBA32_SFLOAT levels
   * @throws IllegalArgumentException for non-finite or out-of-range samples or normal/cut-out usage
   */
  public static MipChain generate(Image image, MipSettings settings, SegmentAllocator allocator) {
    if (settings.normalMap() || settings.alphaCoverageThreshold().isPresent()) {
      throw new IllegalArgumentException("HDR mips do not support normals or cut-out coverage");
    }
    Image source = image.format().isFloat() ? image.withColorSpace(ColorSpace.LINEAR) : image;
    Image base = Images.toWorking(source, allocator);
    checkRange(base, MAX_INPUT, 0);
    var plan = MipGenerator.plan(base.width(), base.height(), base.format(), ColorSpace.LINEAR,
        settings);
    int workers = Math.min(settings.parallelism(), Runtime.getRuntime().availableProcessors());
    var levels = new ArrayList<Image>();
    levels.add(base);
    try (var shared = Arena.ofShared();
        var pool = workers > 1 ? new ForkJoinPool(workers) : null) {
      MemorySegment previous = base.pixels();
      if (pool != null && plan.levels().size() > 1) {
        previous = shared.allocate(previous.byteSize(), 4);
        previous.copyFrom(base.pixels());
      }
      for (int i = 1; i < plan.levels().size(); i++) {
        var src = plan.levels().get(i - 1);
        var dst = plan.levels().get(i);
        long stride = 16L * dst.width();
        long size = Math.multiplyExact(stride, dst.height());
        var output = allocator.allocate(size, 4);
        var raw = pool == null ? output : shared.allocate(size, 4);
        try (var scratch = Arena.ofShared()) {
          var temp = scratch.allocate(Math.multiplyExact(stride, src.height()), 4);
          pass(previous, temp, src.width(), dst.width(), src.height(),
              dst.horizontal(), true, pool);
          pass(temp, raw, dst.width(), dst.width(), dst.height(), dst.vertical(), false, pool);
        }
        if (pool != null) {
          output.copyFrom(raw);
        }
        var level = new Image(dst.width(), dst.height(), base.format(), ColorSpace.LINEAR,
            stride, output);
        checkRange(level, Float.MAX_VALUE, i);
        levels.add(level);
        previous = raw;
      }
    }
    return new MipChain(levels, allocator);
  }

  private static void checkRange(Image level, double limit, int index) {
    for (int y = 0; y < level.height(); y++) {
      for (int x = 0; x < level.width(); x++) {
        long at = y * level.rowStride() + x * 16L;
        for (int c = 0; c < 4; c++) {
          float v = level.pixels().get(FLOAT, at + 4L * c);
          if (!(Math.abs(v) <= limit)) {
            throw new IllegalArgumentException("HDR sample outside finite range at x=" + x
                + ", y=" + y + ", channel=" + "RGBA".charAt(c) + ", level=" + index);
          }
        }
      }
    }
  }

  private static void pass(MemorySegment src, MemorySegment dst, int sourceWidth, int width,
      int height, List<MipPlan.Taps> rows, boolean horizontal, ForkJoinPool pool) {
    long tapStride = horizontal ? 16L : 16L * sourceWidth;
    IntConsumer process = y -> {
      for (int x = 0; x < width; x++) {
        var taps = rows.get(horizontal ? x : y);
        long start = horizontal ? 16L * sourceWidth * y : 16L * x;
        long out = 16L * ((long) width * y + x);
        for (int c = 0; c < 4; c++) {
          float sum = 0f;
          for (int t = 0; t < taps.indices.length; t++) {
            float weight = taps.weights[t] * 0x1.0p-24f;
            float sample = src.get(FLOAT, start + tapStride * taps.indices[t] + 4L * c);
            sum += weight * sample;
          }
          dst.set(FLOAT, out + 4L * c, sum);
        }
      }
    };
    if (pool == null || height == 1) {
      IntStream.range(0, height).forEach(process);
    } else {
      pool.submit(() -> IntStream.range(0, height).parallel().forEach(process)).join();
    }
  }
}
