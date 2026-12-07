package org.dynamisengine.texture.bc;

/** Contract for encoding stored alpha. BC4, BC5 and both signs of BC6H ignore this setting. */
public enum AlphaPolicy {
  /** BC1 accepts binary alpha and preserves it exactly with the RGBA variant. BC2 rounds
   * alpha to four bits, preserving zero and one. BC3 and BC7 preserve binary-alpha blocks
   * exactly, including opaque blocks, and fit other alpha values during compression.
   */
  PRESERVE,
  /** BC1 and BC7 require opaque input. BC1 writes the RGB variant and may select opaque black.
   * BC2 and BC3 write full alpha. BC7 omits alpha from its error and can decode to 254 or 255.
   */
  NONE
}
