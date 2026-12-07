package org.dynamisengine.texture.bc;

/** Khronos BPTC float block descriptions, in increasing bitstream order. */
final class Bc6Mode {
  // R0:9-0 reads ten low-to-high bits into endpoint zero's red channel.
  // Reversed ranges in tags 11 and 15 place the high endpoint bits in reverse order.
  static final Bc6Mode[] MODES = {
      new Bc6Mode(0,
          "G2:4 B2:4 B3:4 R0:9-0 G0:9-0 B0:9-0 R1:4-0 G3:4 G2:3-0 G1:4-0 B3:0 G3:3-0 "
          + "B1:4-0 B3:1 B2:3-0 R2:4-0 B3:2 R3:4-0 B3:3"),
      new Bc6Mode(1,
          "G2:5 G3:4 G3:5 R0:6-0 B3:0 B3:1 B2:4 G0:6-0 B2:5 B3:2 G2:4 B0:6-0 B3:3 B3:5 "
          + "B3:4 R1:5-0 G2:3-0 G1:5-0 G3:3-0 B1:5-0 B2:3-0 R2:5-0 R3:5-0"),
      new Bc6Mode(2,
          "R0:9-0 G0:9-0 B0:9-0 R1:4-0 R0:10 G2:3-0 G1:3-0 G0:10 B3:0 G3:3-0 B1:3-0 B0:10 "
          + "B3:1 B2:3-0 R2:4-0 B3:2 R3:4-0 B3:3"),
      new Bc6Mode(6,
          "R0:9-0 G0:9-0 B0:9-0 R1:3-0 R0:10 G3:4 G2:3-0 G1:4-0 G0:10 G3:3-0 B1:3-0 B0:10 "
          + "B3:1 B2:3-0 R2:3-0 B3:0 B3:2 R3:3-0 G2:4 B3:3"),
      new Bc6Mode(10,
          "R0:9-0 G0:9-0 B0:9-0 R1:3-0 R0:10 B2:4 G2:3-0 G1:3-0 G0:10 B3:0 G3:3-0 B1:4-0 "
          + "B0:10 B2:3-0 R2:3-0 B3:1 B3:2 R3:3-0 B3:4 B3:3"),
      new Bc6Mode(14,
          "R0:8-0 B2:4 G0:8-0 G2:4 B0:8-0 B3:4 R1:4-0 G3:4 G2:3-0 G1:4-0 B3:0 G3:3-0 "
          + "B1:4-0 B3:1 B2:3-0 R2:4-0 B3:2 R3:4-0 B3:3"),
      new Bc6Mode(18,
          "R0:7-0 G3:4 B2:4 G0:7-0 B3:2 G2:4 B0:7-0 B3:3 B3:4 R1:5-0 G2:3-0 G1:4-0 B3:0 "
          + "G3:3-0 B1:4-0 B3:1 B2:3-0 R2:5-0 R3:5-0"),
      new Bc6Mode(22,
          "R0:7-0 B3:0 B2:4 G0:7-0 G2:5 G2:4 B0:7-0 G3:5 B3:4 R1:4-0 G3:4 G2:3-0 G1:5-0 "
          + "G3:3-0 B1:4-0 B3:1 B2:3-0 R2:4-0 B3:2 R3:4-0 B3:3"),
      new Bc6Mode(26,
          "R0:7-0 B3:1 B2:4 G0:7-0 B2:5 G2:4 B0:7-0 B3:5 B3:4 R1:4-0 G3:4 G2:3-0 G1:4-0 "
          + "B3:0 G3:3-0 B1:5-0 B2:3-0 R2:4-0 B3:2 R3:4-0 B3:3"),
      new Bc6Mode(30,
          "R0:5-0 G3:4 B3:0 B3:1 B2:4 G0:5-0 G2:5 B2:5 B3:2 G2:4 B0:5-0 G3:5 B3:3 B3:5 "
          + "B3:4 R1:5-0 G2:3-0 G1:5-0 G3:3-0 B1:5-0 B2:3-0 R2:5-0 R3:5-0"),
      new Bc6Mode(3,
          "R0:9-0 G0:9-0 B0:9-0 R1:9-0 G1:9-0 B1:9-0"),
      new Bc6Mode(7,
          "R0:9-0 G0:9-0 B0:9-0 R1:8-0 R0:10 G1:8-0 G0:10 B1:8-0 B0:10"),
      new Bc6Mode(11,
          "R0:9-0 G0:9-0 B0:9-0 R1:7-0 R0:10-11 G1:7-0 G0:10-11 B1:7-0 B0:10-11"),
      new Bc6Mode(15,
          "R0:9-0 G0:9-0 B0:9-0 R1:3-0 R0:10-15 G1:3-0 G0:10-15 B1:3-0 B0:10-15")
  };
  static final Bc6Mode[] BY_TAG = new Bc6Mode[32];

  static {
    for (var mode : MODES) {
      BY_TAG[mode.tag] = mode;
    }
  }

  final int tag;
  final int subsets;
  final int indexBits;
  final boolean transformed;
  final int[] widths = new int[12];
  private final Field[] fields;

  private record Field(int component, int shift, int bits, boolean reverse) {
    int orient(int value) {
      return reverse ? Integer.reverse(value) >>> (32 - bits) : value;
    }
  }

  private Bc6Mode(int tag, String layout) {
    this.tag = tag;
    subsets = (tag & 3) == 3 ? 1 : 2;
    indexBits = subsets == 1 ? 4 : 3;
    transformed = tag != 3 && tag != 30;
    String[] names = layout.split(" ");
    fields = new Field[names.length];
    for (int i = 0; i < names.length; i++) {
      String name = names[i];
      int component = 3 * Character.digit(name.charAt(1), 10) + "RGB".indexOf(name.charAt(0));
      String[] range = name.substring(3).split("-");
      int high = Integer.parseInt(range[0]);
      int low = range.length == 1 ? high : Integer.parseInt(range[1]);
      widths[component] = Math.max(widths[component], Math.max(high, low) + 1);
      fields[i] = new Field(component, Math.min(high, low), Math.abs(high - low) + 1, high < low);
    }
  }

  void readFields(BlockBits bits, int[] endpoints) {
    java.util.Arrays.fill(endpoints, 0);
    for (var field : fields) {
      endpoints[field.component] |= field.orient(bits.read(field.bits)) << field.shift;
    }
  }

  void writeFields(BlockBits bits, int[] endpoints) {
    bits.put(tag < 2 ? 2 : 5, tag);
    for (var field : fields) {
      int value = endpoints[field.component] >>> field.shift & ((1 << field.bits) - 1);
      bits.put(field.bits, field.orient(value));
    }
  }

  static int extend(int code, int width) {
    return (code << (32 - width)) >> (32 - width);
  }

  static int unquantize(int code, int width, boolean signed) {
    if (width == 16 || code == 0) {
      return code;
    }
    int magnitude = Math.abs(code);
    int max = (1 << (signed ? width - 1 : width)) - 1;
    if (magnitude >= max) {
      return signed ? Integer.signum(code) * 32767 : 65535;
    }
    return Integer.signum(code) * ((magnitude * 32768 + 16384) >> (width - 1));
  }

  // Direct3D tests the sign after final scaling. In particular -1 becomes positive zero.
  static int finish(int value, boolean signed) {
    return signed ? value * 31 / 32 : value * 31 >> 6;
  }
}
