package org.dynamisengine.texture.bc;

/** Khronos Data Format Specification, BPTC mode, partition and fix-up tables. */
final class Bc7Format {
  static final int[] SUBSETS = {3, 2, 3, 2, 1, 1, 1, 2};
  static final int[] PARTITION_BITS = {4, 6, 6, 6, 0, 0, 0, 6};
  static final int[] RGB_BITS = {4, 6, 5, 7, 5, 7, 7, 5};
  static final int[] ALPHA_BITS = {0, 0, 0, 0, 6, 8, 7, 5};
  static final int[] INDEX_BITS = {3, 3, 2, 2, 2, 2, 4, 2};
  static final int[] SECOND_BITS = {0, 0, 0, 0, 3, 2, 0, 0};
  static final int[][] WEIGHTS = {{}, {}, {0, 21, 43, 64}, {0, 9, 18, 27, 37, 46, 55, 64},
      {0, 4, 9, 13, 17, 21, 26, 30, 34, 38, 43, 47, 51, 55, 60, 64}};

  // Two low-to-high bits per texel in scan order, starting at the top left.
  private static final int[] TWO = {
      0x50505050, 0x40404040, 0x54545454, 0x54505040, 0x50404000, 0x55545450,
      0x55545040, 0x54504000, 0x50400000, 0x55555450, 0x55544000, 0x54400000,
      0x55555440, 0x55550000, 0x55555500, 0x55000000, 0x55150100, 0x00004054,
      0x15010000, 0x00405054, 0x00004050, 0x15050100, 0x05010000, 0x40505054,
      0x00404050, 0x05010100, 0x14141414, 0x05141450, 0x01155440, 0x00555500,
      0x15014054, 0x05414150, 0x44444444, 0x55005500, 0x11441144, 0x05055050,
      0x05500550, 0x11114444, 0x41144114, 0x44111144, 0x15055054, 0x01055040,
      0x05041050, 0x05455150, 0x14414114, 0x50050550, 0x41411414, 0x00141400,
      0x00041504, 0x00105410, 0x10541000, 0x04150400, 0x50410514, 0x41051450,
      0x05415014, 0x14054150, 0x41050514, 0x41505014, 0x40011554, 0x54150140,
      0x50505500, 0x00555050, 0x15151010, 0x54540404
  };
  private static final int[] THREE = {
      0xaa685050, 0x6a5a5040, 0x5a5a4200, 0x5450a0a8, 0xa5a50000, 0xa0a05050,
      0x5555a0a0, 0x5a5a5050, 0xaa550000, 0xaa555500, 0xaaaa5500, 0x90909090,
      0x94949494, 0xa4a4a4a4, 0xa9a59450, 0x2a0a4250, 0xa5945040, 0x0a425054,
      0xa5a5a500, 0x55a0a0a0, 0xa8a85454, 0x6a6a4040, 0xa4a45000, 0x1a1a0500,
      0x0050a4a4, 0xaaa59090, 0x14696914, 0x69691400, 0xa08585a0, 0xaa821414,
      0x50a4a450, 0x6a5a0200, 0xa9a58000, 0x5090a0a8, 0xa8a09050, 0x24242424,
      0x00aa5500, 0x24924924, 0x24499224, 0x50a50a50, 0x500aa550, 0xaaaa4444,
      0x66660000, 0xa5a0a5a0, 0x50a050a0, 0x69286928, 0x44aaaa44, 0x66666600,
      0xaa444444, 0x54a854a8, 0x95809580, 0x96969600, 0xa85454a8, 0x80959580,
      0xaa141414, 0x96960000, 0xaaaa1414, 0xa05050a0, 0xa0a5a5a0, 0x96000000,
      0x40804080, 0xa9a8a9a8, 0xaaaaaa44, 0x2a4a5254
  };
  // Use the numerical anchor-index tables. The bold patterns in Khronos's illustration
  // disagree for two-subset partition 35 and three-subset partition 1.
  private static final int[] FIX_TWO = {
      15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15,
      15, 2, 8, 2, 2, 8, 8, 15, 2, 8, 2, 2, 8, 8, 2, 2,
      15, 15, 6, 8, 2, 8, 15, 15, 2, 8, 2, 2, 2, 15, 15, 6,
      6, 2, 6, 8, 15, 15, 2, 2, 15, 15, 15, 15, 15, 2, 2, 15
  };
  private static final int[] FIX_THREE_1 = {
      3, 3, 15, 15, 8, 3, 15, 15, 8, 8, 6, 6, 6, 5, 3, 3,
      3, 3, 8, 15, 3, 3, 6, 10, 5, 8, 8, 6, 8, 5, 15, 15,
      8, 15, 3, 5, 6, 10, 8, 15, 15, 3, 15, 5, 15, 15, 15, 15,
      3, 15, 5, 5, 5, 8, 5, 10, 5, 10, 8, 13, 15, 12, 3, 3
  };
  private static final int[] FIX_THREE_2 = {
      15, 8, 8, 3, 15, 15, 3, 8, 15, 15, 15, 15, 15, 15, 15, 8,
      15, 8, 15, 3, 15, 8, 15, 8, 3, 15, 6, 10, 15, 15, 10, 8,
      15, 3, 15, 10, 10, 8, 9, 10, 6, 15, 8, 15, 3, 6, 6, 8,
      15, 3, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 3, 15, 15, 8
  };

  private Bc7Format() {}

  static int partition(int subsets, int id) {
    return switch (subsets) {
      case 2 -> TWO[id];
      case 3 -> THREE[id];
      default -> 0;
    };
  }

  static int anchor(int subsets, int id, int subset) {
    if (subset == 0) {
      return 0;
    }
    return subsets == 2 ? FIX_TWO[id] : (subset == 1 ? FIX_THREE_1[id] : FIX_THREE_2[id]);
  }

  static boolean pbits(int mode) {
    return mode == 0 || mode == 1 || mode == 3 || mode == 6 || mode == 7;
  }

  static int expand(int code, int bits) {
    int aligned = code << (8 - bits);
    return aligned | (aligned >>> bits);
  }

  static int mix(int low, int high, int weight) {
    return ((64 - weight) * low + weight * high + 32) >> 6;
  }
}
