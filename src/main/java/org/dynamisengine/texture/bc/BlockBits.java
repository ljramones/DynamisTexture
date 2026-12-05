package org.dynamisengine.texture.bc;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;

/** A 128-bit little-endian BC7 cursor. Fields have at most eight bits. */
final class BlockBits {
  private static final ValueLayout.OfLong WORD =
      ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
  private long low;
  private long high;
  private int position;

  void readFrom(MemorySegment blocks, long offset) {
    low = blocks.get(WORD, offset);
    high = blocks.get(WORD, offset + 8);
    position = 0;
  }

  int read(int count) {
    int start = position;
    position += count;
    long bits = start < 64 ? low >>> start : high >>> (start - 64);
    if (start < 64 && position > 64) {
      bits |= high << (64 - start);
    }
    return (int) bits & ((1 << count) - 1);
  }

  void clear() {
    position = 0;
    low = 0;
    high = 0;
  }

  void put(int count, int value) {
    if (position < 64) {
      low |= (long) value << position;
      if (position + count > 64) {
        high |= value >>> (64 - position);
      }
    } else {
      high |= (long) value << (position - 64);
    }
    position += count;
  }

  void writeTo(MemorySegment blocks, long offset) {
    if (position != 128) {
      throw new IllegalStateException("BC7 block length " + position);
    }
    blocks.set(WORD, offset, low);
    blocks.set(WORD, offset + 8, high);
  }
}
