package org.dynamisengine.texture.mip;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.*;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import org.dynamisengine.texture.decode.*;
import org.dynamisengine.texture.image.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class MipGeneratorTest {
  private static final ValueLayout.OfFloat LE = ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final MipSettings.Filter BOX = MipSettings.Filter.BOX;
  private static final MipSettings.Filter KAISER = MipSettings.Filter.KAISER;
  private static final MipSettings.EdgeMode CLAMP = MipSettings.EdgeMode.CLAMP;
  private static final MipSettings.EdgeMode WRAP = MipSettings.EdgeMode.WRAP;
  private static final MipSettings.EdgeMode MIRROR = MipSettings.EdgeMode.MIRROR;
  interface Samples {
    double at(int x, int y, int channel);
  }

  private static void assertChannels(Image image, Samples expected, double tolerance) {
    for (int y = 0; y < image.height(); y++) {
      for (int x = 0; x < image.width(); x++) {
        for (int c = 0; c < 4; c++) {
          assertEquals(expected.at(x, y, c), sample(image, x, y, c), tolerance);
        }
      }
    }
  }

  static Image floats(int w, int h, Samples f) {
    var pixels = MemorySegment.ofArray(new byte[w*h*16]);
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        for (int c = 0; c < 4; c++) {
          pixels.set(LE, ((long) (y * w + x) * 4 + c) * 4, (float) f.at(x, y, c));
        }
      }
    }
    return new Image(w, h, PixelFormat.RGBA32_SFLOAT, ColorSpace.LINEAR, 16L*w, pixels);
  }
  static MipSettings settings(MipSettings.Filter f, MipSettings.EdgeMode edge, boolean weighted,
      boolean normal, OptionalDouble threshold, int workers) {
    return new MipSettings(f, edge, weighted, threshold, normal, workers);
  }
  static MipSettings policy(MipSettings.Filter f, MipSettings.EdgeMode e) {
    return settings(f, e, false, false, OptionalDouble.empty(), 1);
  }
  static double sample(Image i, int x, int y, int c) {
    if (i.format() == PixelFormat.RGBA32_SFLOAT) {
      return i.pixels().get(LE, y*i.rowStride()+(4L*x+c)*4);
    }
    assertEquals(PixelFormat.RGBA32_Q24, i.format());
    return i.pixels().get(IntegerPixels.Q24, y*i.rowStride()+(4L*x+c)*4) * 0x1.0p-24;
  }

  @ParameterizedTest
  @CsvSource({"1,1,1","1,1000,10","255,129,8","4096,4096,13"})
  void levelSizes(int w, int h, int count) {
    try (var arena = Arena.ofConfined()) {
      Image src = new Image(w, h, PixelFormat.R8_UNORM, ColorSpace.LINEAR, w, arena.allocate((long)w*h));
      var levels = MipGenerator.generate(src, policy(BOX, CLAMP), arena).levels();
      assertEquals(count, levels.size());
      for (int i = 0; i<count; i++) {
        assertEquals(Math.max(1, w >> i), levels.get(i).width());
        assertEquals(Math.max(1, h >> i), levels.get(i).height());
      }
    }
  }

  @Test void allocatorOwnsEveryReturnedLevelAndQuantizedLevel() {
    List<Long> addresses = new ArrayList<>();
    try (var arena = Arena.ofConfined()) {
      SegmentAllocator owner = (size, align) -> {
        var segment = arena.allocate(size, align);
        addresses.add(segment.address());
        return segment;
      };
      Image src = floats(16, 17, (x, y, c) -> (x+y+c)/48.);
      var chain = MipGenerator.generate(src, settings(BOX, CLAMP, false, false, OptionalDouble.empty(), 8), owner);
      var bytes = Quantize.toRgba8(chain, ColorSpace.LINEAR);
      var actual = Stream.concat(chain.levels().stream(), bytes.levels().stream())
          .map(i -> i.pixels().address()).toList();
      assertEquals(actual, addresses);
      assertThrows(UnsupportedOperationException.class, () -> chain.levels().clear());
    }
  }

  static Stream<Arguments> meanSizes() {
    var cases = Stream.<Arguments>builder();
    for (int w = 1; w <= 17; w++) {
      for (int h = 1; h <= 17; h++) {
        cases.add(Arguments.of(w, h));
      }
    }
    return cases.add(Arguments.of(255, 129)).add(Arguments.of(1, 1000)).build();
  }

  @ParameterizedTest(name="mean {0}x{1}") @MethodSource("meanSizes")
  void boxPreservesEachChannelMean(int w, int h) {
    Image src = floats(w, h, (x, y, c) -> ((x*29+y*13+x*y*5+c*17)%251+1)/252.);
    try (var arena = Arena.ofConfined()) {
      var levels = MipGenerator.generate(src, policy(BOX, CLAMP), arena).levels();
      for (int c = 0; c<4; c++) {
        double expected = mean(src, c);
        for (int i = 0; i < levels.size(); i++) {
          // Two rounded passes per level and the Q24 residual assignment on odd axes.
          assertEquals(expected, mean(levels.get(i), c), (1 + 9 * i) * 0x1.0p-24);
        }
      }
    }
  }

  private static double mean(Image img, int c) {
    double sum = 0;
    for (int y = 0; y < img.height(); y++) {
      for (int x = 0; x < img.width(); x++) {
        sum += sample(img, x, y, c);
      }
    }
    return sum/(img.width()*img.height());
  }

  @Test void srgbCheckerFiltersInLinearLight() {
    var src = new Image(2, 2, PixelFormat.R8_UNORM, ColorSpace.SRGB, 2,
        MemorySegment.ofArray(new byte[]{0, -1, -1, 0}));
    var chain = MipGenerator.generate(src, MipSettings.defaults());
    assertEquals(0.5, sample(chain.levels().getLast(), 0, 0, 0));
    var packed = Quantize.toRgba8(chain, ColorSpace.SRGB).levels().getLast();
    assertEquals(ColorSpace.SRGB, packed.colorSpace());
    assertEquals(188, packed.pixels().get(ValueLayout.JAVA_BYTE, 0)&255);
  }

  @Test void quantizationKeepsAlphaLinearAndClampsColour() {
    var input = floats(1, 1, (x, y, channel) -> switch (channel) {
      case 0 -> -0.5;
      case 1 -> 0.5;
      case 2 -> 2.0;
      default -> 0.5;
    });
    var chain = MipGenerator.generate(input, MipSettings.defaults());
    for (ColorSpace target : ColorSpace.values()) {
      var output = Quantize.toRgba8(chain, target).levels().getFirst();
      int green = target == ColorSpace.SRGB ? 188 : 128;
      assertArrayEquals(new byte[] {0, (byte) green, -1, (byte) 128},
          output.pixels().toArray(ValueLayout.JAVA_BYTE));
    }
  }

  @Test void transparentRedDoesNotTintGreen() {
    var src = floats(2, 2, (x, y, c) -> x+y==0 ? (c==0 ? 1:0) : c==1||c==3 ? 1:0);
    var last = MipGenerator.generate(src, MipSettings.defaults()).levels().getLast();
    assertEquals(0, sample(last, 0, 0, 0));
    assertEquals(1, sample(last, 0, 0, 1));
    assertEquals(0.75, sample(last, 0, 0, 3));
  }

  @Test void zeroAlphaUsesUnweightedColour() {
    var src = floats(2, 1, (x, y, c) -> c==0 ? x:0);
    var last = MipGenerator.generate(src, MipSettings.defaults()).levels().getLast();
    assertEquals(0.5, sample(last, 0, 0, 0));
  }

  static MipChain leaves(boolean coverage) throws Exception {
    var path = Path.of("src/test/resources/fixtures/mip/plant-leaves.png");
    var src = ImageDecoders.decode(path, DecodeOptions.defaults()).image();
    return MipGenerator.generate(src, settings(BOX, CLAMP, true, false,
        coverage?OptionalDouble.of(0.5):OptionalDouble.empty(), 1));
  }
  static double coverage(Image image) {
    int pass = 0;
    for (int y = 0; y < image.height(); y++) {
      for (int x = 0; x < image.width(); x++) {
        if (sample(image, x, y, 3) >= 0.5) {
          pass++;
        }
      }
    }
    return (double)pass/(image.width()*image.height());
  }

  @Test void cutoutCoverageTracksBaseWithinOneTexelOrOnePercent() throws Exception {
    var scaled = leaves(true).levels();
    var raw = leaves(false).levels();
    double base = coverage(raw.getFirst());
    for (int i = 0; i<scaled.size();i++) {
      Image level = scaled.get(i);
      assertEquals(base, coverage(level), Math.max(0.01, 1.0/(level.width()*level.height())));
      System.out.printf(Locale.ROOT,"Coverage %dx%d raw %.8f scaled %.8f%n",
          level.width(), level.height(), coverage(raw.get(i)), coverage(level));
    }
  }

  private static MipChain normals() {
    var src = floats(19, 13, (x, y, c) -> switch (c) {
      case 0 -> (x%7)/6.; case 1 -> (y%5)/4.; case 2 -> .8; default -> (x%3)/2.;
    });
    return MipGenerator.generate(src, settings(KAISER, WRAP, true, true, OptionalDouble.empty(), 4));
  }

  @Test void workingNormalsHaveUnitLength() {
    for (Image level : normals().levels()) {
      for (int y = 0; y < level.height(); y++) {
        for (int x = 0; x < level.width(); x++) {
          double squared = 0;
          for (int c = 0; c < 3; c++) {
            squared += StrictMath.pow(2 * sample(level, x, y, c) - 1, 2);
          }
          assertEquals(1, StrictMath.sqrt(squared), 3e-5);
        }
      }
    }
  }

  @Test void quantizedNormalsHaveBoundedLengthError() {
    for (var level : Quantize.toRgba8(normals(), ColorSpace.LINEAR).levels()) {
      for (long at = 0; at<level.pixels().byteSize();at+=4) {
        double sq = 0;
        for (int c = 0; c<3; c++) sq+=StrictMath.pow(2*(level.pixels().get(ValueLayout.JAVA_BYTE, at+c)&255)/255.-1, 2);
        assertEquals(1, StrictMath.sqrt(sq), .014);
      }
    }
  }

  @Test void oppositeNormalsUsePositiveZFallback() {
    var src = floats(2, 1, (x, y, c) -> c==0?x : c==3?x:.5);
    var last = MipGenerator.generate(src, settings(BOX, CLAMP, true, true, OptionalDouble.empty(), 1)).levels().getLast();
    assertEquals(0.5, sample(last, 0, 0, 0));
    assertEquals(0.5, sample(last, 0, 0, 1));
    assertEquals(1, sample(last, 0, 0, 2));
    assertEquals(0.5, sample(last, 0, 0, 3));
  }

  @ParameterizedTest @EnumSource(MipSettings.Filter.class)
  void wrapCommutesWithLevelAlignedCircularShifts(MipSettings.Filter filter) {
    Samples pattern=(x, y, c) -> ((x*71+y*37+c*19)%193)/192.;
    var base = MipGenerator.generate(floats(32, 32, pattern), policy(filter, WRAP)).levels();
    for (int k = 0; k<base.size();k++) {
      int delta = 1<<k;
      var shifted = floats(32, 32, (x, y, c) -> pattern.at((x+delta)%32, (y+delta)%32, c));
      var check = MipGenerator.generate(shifted, policy(filter, WRAP)).levels().get(k);
      var orig = base.get(k);
      assertChannels(check, (x, y, c) -> sample(orig, (x + 1) % orig.width(),
          (y + 1) % orig.height(), c), 0);
    }
  }

  @ParameterizedTest @EnumSource(MipSettings.Filter.class)
  void mirrorPreservesLeftRightSymmetry(MipSettings.Filter filter) {
    var src = floats(29, 7, (x, y, c) -> ((Math.min(x, 28-x)*29+y*11+c*7)%53)/52.);
    for (Image level : MipGenerator.generate(src, policy(filter, MIRROR)).levels()) {
      assertChannels(level, (x, y, c) -> sample(level, level.width() - 1 - x, y, c), 4.0 / (1 << 24));
    }
  }

  static Stream<Arguments> kernels() {
    return Arrays.stream(MipSettings.Filter.values()).flatMap(f -> Arrays.stream(MipSettings.EdgeMode.values()).map(e -> Arguments.of(f, e)));
  }
  @ParameterizedTest @MethodSource("kernels")
  void constantSurvivesEachKernelAndEdge(MipSettings.Filter f, MipSettings.EdgeMode edge) {
    var src = floats(3, 9, (x, y, c) -> .25+c/8.);
    for (Image level : MipGenerator.generate(src, policy(f, edge)).levels()) {
      assertChannels(level, (x, y, c) -> 0.25 + c / 8.0, 0);
    }
  }

  private static double gain(MipSettings.Filter filter, double f) {
    var src = floats(160, 1, (x, y, c) -> c==3?1:.5+.25*StrictMath.sin(2*StrictMath.PI*f*x));
    var out = MipGenerator.generate(src, policy(filter, WRAP)).levels().get(1);
    double power = 0;
    for (int x = 0; x<out.width();x++) power+=StrictMath.pow(sample(out, x, 0, 0)-.5, 2);
    return StrictMath.sqrt(2*power/out.width())/.25;
  }

  @ParameterizedTest @ValueSource(doubles={.1, .375})
  void boxGainMatchesTwoTapResponse(double f) {
    assertEquals(StrictMath.cos(StrictMath.PI*f), gain(BOX, f), 1e-3);
  }
  @Test void kaiserPassbandGain() { assertTrue(gain(KAISER, .2/2)>=.9); }
  @Test void kaiserStopbandGain() { assertTrue(gain(KAISER, .75/2)<=.1); }

  @ParameterizedTest @EnumSource(MipSettings.Filter.class)
  void parallelismDoesNotChangeAnySample(MipSettings.Filter filter) {
    Image src = floats(37, 64, (x, y, c) -> ((x*47+y*23+c*29)%121)/120.);
    try (var arena = Arena.ofConfined()) {
      for (var policy : List.of(
          settings(filter, MIRROR, true, false, OptionalDouble.of(0.5), 1),
          settings(filter, WRAP, false, true, OptionalDouble.empty(), 1),
          settings(filter, CLAMP, false, false, OptionalDouble.empty(), 1))) {
        var one = MipGenerator.generate(src, policy, arena);
        for (int workers : new int[] {2, 8}) {
          var parallelPolicy = settings(filter, policy.edgeMode(), policy.alphaWeighted(),
              policy.normalMap(), policy.alphaCoverageThreshold(), workers);
          var parallel = MipGenerator.generate(src, parallelPolicy, arena);
          for (int i = 0; i < one.levels().size(); i++) {
            assertEquals(-1, one.levels().get(i).pixels().mismatch(parallel.levels().get(i).pixels()));
          }
        }
      }
    }
  }
}
