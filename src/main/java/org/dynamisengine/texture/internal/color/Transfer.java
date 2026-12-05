package org.dynamisengine.texture.internal.color;

/** IEC 61966-2-1 transfer functions. */
public final class Transfer {
  private static final double[] DECODE = new double[256];

  static {
    for (int code = 0; code < DECODE.length; code++) {
      DECODE[code] = srgbToLinear(code / 255.0);
    }
  }

  private Transfer() {}

  public static double srgbToLinear(double value) {
    return value <= 0.04045 ? value / 12.92 : StrictMath.pow((value + 0.055) / 1.055, 2.4);
  }

  public static double fromSrgb8(int code) {

    return DECODE[code];

  }

  /** Encodes linear light as an eight-bit sRGB channel. */
  public static int linearToSrgb8(double value) {
    double v = Math.clamp(value, 0, 1);
    double encoded = v <= 0.0031308 ? 12.92 * v : 1.055 * StrictMath.pow(v, 1 / 2.4) - 0.055;
    return toUnorm8(encoded);
  }

  public static int toUnorm8(double value) {
    return (int) StrictMath.floor(255 * Math.clamp(value, 0, 1) + 0.5);
  }
}
