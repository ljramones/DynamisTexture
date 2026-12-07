package org.dynamisengine.texture.bc;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.Arrays;
import java.util.Random;
import org.dynamisengine.texture.image.*;
import org.junit.jupiter.api.Test;

class ColourEncoderTest {
  private static final ValueLayout.OfLong LE = ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private static final BlockSettings BEST = new BlockSettings(BlockQuality.BEST, AlphaPolicy.PRESERVE, 1);

  // Enumerate each ordered pair of 5-bit or 6-bit endpoint codes. Keep the minimum for
  // each target byte, selector and possible relationship between the two endpoint codes.
  private static int[][][][] componentOracle(int bits) {
    int[][][][] best = new int[2][4][4][256];
    for (var mode : best) {
      for (var selector : mode) {
        for (var relation : selector) {
          Arrays.fill(relation, Integer.MAX_VALUE / 8);
        }
      }
    }
    for (int a = 0; a < 1 << bits; a++) {
      for (int b = 0; b < 1 << bits; b++) {
        int u = (a << (8 - bits)) | (a >>> (2 * bits - 8));
        int v = (b << (8 - bits)) | (b >>> (2 * bits - 8));
        int[][] palettes = {{u, v, (u + v) / 2, 0},
            {u, v, (int) Math.round((2 * u + v) / 3.0), (int) Math.round((u + 2 * v) / 3.0)}};
        for (int m = 0; m < 2; m++) {
          for (int k = 0; k < 4; k++) {
            var row = best[m][k];
            int relation = a == b ? 0 : a < b ? 1 : 2;
            for (int x = 0; x < 256; x++) {
              int d = x - palettes[m][k];
              row[relation][x] = Math.min(row[relation][x], d * d);
              row[3][x] = Math.min(row[3][x], d * d);
            }
          }
        }
      }
    }
    return best;
  }

  private static int optimum(int[][][][] five, int[][][][] six, int r, int g, int b,
      boolean colourOnly, boolean transparent) {
    int best = Integer.MAX_VALUE;
    for (int m = colourOnly ? 1 : 0; m <= (transparent ? 0 : 1); m++) {
      for (int k = 0; k < (m == 0 ? 3 : 4); k++) {
        int sign = m == 0 ? 1 : 2;
        // The first differing component in RGB order decides the packed 565 word order.
        for (int pivot = 0; pivot < 3; pivot++) {
          int error = five[m][k][pivot == 0 ? sign : 0][r]
              + six[m][k][pivot == 0 ? 3 : pivot == 1 ? sign : 0][g]
              + five[m][k][pivot == 2 ? sign : 3][b];
          best = Math.min(best, error);
        }
        if (m == 0 || colourOnly && k == 0) {
          best = Math.min(best, five[m][k][0][r] + six[m][k][0][g] + five[m][k][0][b]);
        }
      }
    }
    return best;
  }

  @Test void allGraysAndSeventeenLevelGridMatchIndependentOrderedEndpointOracle() throws Exception {
    var five = componentOracle(5);
    var six = componentOracle(6);
    for (int sample = 0; sample < 256 + 17 * 17 * 17; sample++) {
      int i = sample - 256;
      int r = i < 0 ? sample : Math.min(255, (i / 289) * 16);
      int g = i < 0 ? sample : Math.min(255, (i / 17 % 17) * 16);
      int b = i < 0 ? sample : Math.min(255, (i % 17) * 16);
      for (int variant = 0; variant < 3; variant++) {
        boolean transparent = variant == 1;
        boolean fourOnly = variant == 2;
        var family = fourOnly ? BlockFormat.BC2 : BlockFormat.BC1;
        byte[] rgba = new byte[64];
        for (int t = 0; t < 16; t++) {
          rgba[4 * t] = (byte) r;
          rgba[4 * t + 1] = (byte) g;
          rgba[4 * t + 2] = (byte) b;
          rgba[4 * t + 3] = (byte) (transparent && t == 15 ? 0 : 255);
        }
        var image = Bc7Fixtures.image(4, 4, rgba);
        var encoded = BlockEncoder.encode(image, family, BEST);
        var vk = BlockEncoder.vkFormat(family, image, AlphaPolicy.PRESERVE);
        var actual = BlockDecoder.decodeBlock(vk, encoded);
        int dr = r - (actual[0] & 255), dg = g - (actual[1] & 255), db = b - (actual[2] & 255);
        assertEquals(optimum(five, six, r, g, b, fourOnly, transparent), dr * dr + dg * dg + db * db,
            "RGB " + r + "," + g + "," + b + " variant " + variant);
      }
    }
  }

  @Test void equalIdealErrorsPreferNarrowerSolidAndNonSolidEndpoints() throws Exception {
    byte[] grey = new byte[64];
    Arrays.fill(grey, (byte) 101);
    for (int i = 3; i < grey.length; i += 4) grey[i] = -1;
    byte[] patterned = java.util.HexFormat.of().parseHex(
        "333132ff34312dff303330ff2f312fff32322eff2f322cff2e2e2fff303130ff"
            + "2c3032ff343331ff2f3430ff332f34ff303032ff312f34ff2d3131ff342d2fff");
    for (byte[] source : new byte[][]{grey, patterned}) {
      var image = Bc7Fixtures.image(4, 4, source);
      var encoded = BlockEncoder.encode(image, BlockFormat.BC2, BEST);
      var vk = BlockEncoder.vkFormat(BlockFormat.BC2, image, AlphaPolicy.PRESERVE);
      byte[] decoded = BlockDecoder.decodeBlock(vk, encoded);
      int error = 0;
      for (int i = 0; i < source.length; i++) {
        int delta = (source[i] & 255) - (decoded[i] & 255);
        error += delta * delta;
      }
      int endpoints = (int) encoded.get(LE, 8);
      assertEquals(source == grey ? 0 : 183, error);
      assertEquals(source == grey ? 17 : 8, SolidColour.spread(endpoints & 65535, endpoints >>> 16));
    }
  }

  @Test void bc3BestMatchesConstrainedAlphaOracle() {
    assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
      int[][] costs = ScalarEncoderTest.oracle(false);
      int[] sums = new int[65536];
      for (byte[] alpha : ScalarEncoderTest.blocks()) {
        byte[] rgba = new byte[64];
        for (int i = 0; i < 16; i++) {
          rgba[4 * i + 3] = alpha[i];
        }
        var encoded = BlockEncoder.encode(Bc7Fixtures.image(4, 4, rgba), BlockFormat.BC3, BEST);
        // The unconstrained minimum is a lower bound. For binary or solid-opaque sources
        // it is zero and feasible under PRESERVE, which selects exact endpoints.
        assertEquals(ScalarEncoderTest.optimum(alpha, costs, sums),
            ScalarEncoderTest.error(alpha, encoded.get(LE, 0), false));
      }
    });
  }

  @Test void alphaContractsAndPartialEdgesAtEveryQuality() throws Exception {
    Random random = new Random(42);
    for (int[] size : new int[][]{{1,1}, {3,5}, {5,3}, {6,6}}) {
      int w = size[0], h = size[1];
      for (var format : new BlockFormat[]{BlockFormat.BC1, BlockFormat.BC2, BlockFormat.BC3}) {
        for (var policy : AlphaPolicy.values()) {
          for (var quality : BlockQuality.values()) {
            byte[] raw = new byte[w * h * 4];
            random.nextBytes(raw);
            for (int i = 3; i < raw.length; i += 4) {
              if (format == BlockFormat.BC1 || format == BlockFormat.BC3 && policy == AlphaPolicy.PRESERVE) {
                raw[i] = (byte) (policy == AlphaPolicy.NONE || raw[i] < 0 ? 255 : 0);
              }
            }
            byte[] padded = new byte[(4 * w + 9) * h];
            random.nextBytes(padded);
            for (int y = 0; y < h; y++) {
              System.arraycopy(raw, y * w * 4, padded, y * (4 * w + 9), 4 * w);
            }
            var src = Bc7Fixtures.image(w, h, raw);
            var paddedSrc = new Image(w, h, src.format(), src.colorSpace(), 4L * w + 9,
                MemorySegment.ofArray(padded));
            var one = new BlockSettings(quality, policy, 1);
            var encoded = BlockEncoder.encode(src, format, one);
            assertEquals(-1, encoded.mismatch(BlockEncoder.encode(paddedSrc, format, new BlockSettings(quality, policy, 8))));
            var vk = BlockEncoder.vkFormat(format, src, policy);
            var got = BlockDecoder.decode(vk, encoded, w, h).pixels();
            for (int i = 3; i < raw.length; i += 4) {
              int a = raw[i] & 255;
              int expected = policy == AlphaPolicy.NONE ? 255 : format == BlockFormat.BC2 ? 17 * ((a * 15 + 127) / 255) : a;
              assertEquals(expected, got.get(ValueLayout.JAVA_BYTE, i) & 255);
            }
            if (format == BlockFormat.BC1) {
              raw[3] = 42;
              assertThrows(IllegalArgumentException.class, () -> BlockEncoder.encode(Bc7Fixtures.image(w, h, raw), format, one));
            }
          }
        }
      }
    }
  }
}
