package org.dynamisengine.texture.decode;

import static org.junit.jupiter.api.Assertions.*;
import static org.dynamisengine.texture.testing.PngChunkWriter.*;

import com.sun.management.ThreadMXBean;
import java.io.ByteArrayInputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.SegmentAllocator;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.dynamisengine.texture.image.*;
import org.junit.jupiter.api.Test;

class PngDecoderTest {
  static DecodedImage decode(byte[] bytes, DecodeOptions options) throws Exception {
    return ImageDecoders.decode(ByteBuffer.wrap(bytes), "case.png", options);
  }
  static DecodedImage read(byte[] bytes) throws Exception { return decode(bytes, DecodeOptions.defaults()); }
  static void failure(byte[] file, TextureFormatException.Reason reason) {
    var ex = assertThrows(TextureFormatException.class, () -> read(file));
    assertEquals(reason, ex.reason(), ex.toString());
    assertEquals("case.png", ex.source());
  }

  @Test void signaturesEntryPointsAndStreamCeiling() throws Exception {
    var ex = assertThrows(TextureFormatException.class, () -> read(new byte[] {1, 2, 15}));
    assertEquals(TextureFormatException.Reason.UNSUPPORTED, ex.reason());
    assertTrue(ex.getMessage().contains("01 02 0f"));
    byte[] png = gray();
    ByteBuffer b = ByteBuffer.allocateDirect(png.length + 4).order(ByteOrder.LITTLE_ENDIAN);
    b.position(4).put(png).flip().position(4);
    var image = ImageDecoders.decode(b, "direct", DecodeOptions.defaults()).image();
    assertEquals(4, b.position());
    assertEquals(ByteOrder.LITTLE_ENDIAN, b.order());
    assertEquals(93, image.pixels().get(java.lang.foreign.ValueLayout.JAVA_BYTE, 0));
    for (int size : new int[] {png.length, 16384, 16385, 34000}) {
      byte[] data = Arrays.copyOf(png, size); // trailing data after IEND
      var options = new DecodeOptions(new DecodeLimits(2, 2, 4, 20, 20, size),
          Optional.empty(), Arena.ofAuto());
      assertEquals(1, ImageDecoders.decode(new ByteArrayInputStream(data), "stream", options).image().width());
      var limit = assertThrows(TextureFormatException.class, () -> ImageDecoders.decode(
          new ByteArrayInputStream(Arrays.copyOf(data, size + 1)), "stream", options));
      assertEquals(TextureFormatException.Reason.LIMIT_EXCEEDED, limit.reason());
    }
  }

  @Test void threeMiBStreamMatchesMappedPixels(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
      throws Exception {
    var file = dir.resolve("large.png");
    var png = Arrays.copyOf(java.nio.file.Files.readAllBytes(PngReference.SUITE.resolve("basi6a16.png")),
        3 * 1024 * 1024);
    java.nio.file.Files.write(file, png);
    var expected = ImageDecoders.decode(file, PngReference.LINEAR);
    var actual = ImageDecoders.decode(new ByteArrayInputStream(png), "stream", PngReference.LINEAR);
    assertArrayEquals(PngReference.canonical(expected.image()), PngReference.canonical(actual.image()));
  }

  @Test void finalLayoutHonoursByteCeilingAndCallerAllocator() throws Exception {
    byte[] png = rgb(new Chunk("tRNS", new byte[] {0, 17, 0, 42, 0, 93}));
    var narrow = new DecodeOptions(new DecodeLimits(1, 1, 1, 3, 64, 1024),
        Optional.empty(), Arena.ofAuto());
    var error = assertThrows(TextureFormatException.class, () -> decode(png, narrow));
    assertEquals(TextureFormatException.Reason.LIMIT_EXCEEDED, error.reason());
    byte[] rgba = new byte[4];
    var options = new DecodeOptions(DecodeLimits.DEFAULT, Optional.empty(), (size, alignment) -> {
      assertEquals(4, size);
      return java.lang.foreign.MemorySegment.ofArray(rgba);
    });
    assertTrue(decode(png, options).image().pixels().isReadOnly());
    assertArrayEquals(new byte[] {17, 42, 93, 0}, rgba);
  }

  @Test void containerOrderCrcDeflateAndAnimationDefaults() throws Exception {
    var chunks = chunks(gray());
    var h = chunks.getFirst();
    var end = chunks.getLast();
    var idat = chunks.get(1);
    byte[] z = idat.data();
    Chunk a = new Chunk("IDAT", Arrays.copyOfRange(z, 0, 2));
    Chunk b = new Chunk("IDAT", Arrays.copyOfRange(z, 2, z.length));
    var empty = new Chunk("IDAT", new byte[0]);
    var ancillary = new Chunk("aaAa", new byte[] {7});
    // The default image is separate from the single animation frame, whose gray sample is 71.
    var animation = new Chunk("acTL", ByteBuffer.allocate(8).putInt(1).putInt(0).array());
    var control = new Chunk("fcTL", ByteBuffer.allocate(26).putInt(0).putInt(1).putInt(1).array());
    byte[] frame = zip(new byte[] {0, 71});
    var animatedData = new Chunk("fdAT", ByteBuffer.allocate(4 + frame.length).putInt(1).put(frame).array());
    var valid = write(List.of(h, animation, ancillary, a, empty, b, control, animatedData, end));
    assertEquals(93, read(valid).image().pixels().get(java.lang.foreign.ValueLayout.JAVA_BYTE, 0));
    failure(write(List.of(h, a, ancillary, b, end)), TextureFormatException.Reason.MALFORMED);
    failure(write(List.of(h, idat, h, end)), TextureFormatException.Reason.MALFORMED);
    failure(write(List.of(h, new Chunk("PLTE", new byte[3]), idat, end)), TextureFormatException.Reason.MALFORMED);
    failure(write(List.of(h, new Chunk("AaAa", new byte[0]), idat, end)), TextureFormatException.Reason.UNSUPPORTED);
    byte[] corrupt = gray(); corrupt[corrupt.length - 1] ^= 1;
    failure(corrupt, TextureFormatException.Reason.MALFORMED);
    z[z.length - 1] ^= 1; // bad Adler-32 inside a chunk with a valid CRC-32
    failure(write(List.of(h, idat, end)), TextureFormatException.Reason.MALFORMED);
    for (byte[] samples : List.of(new byte[] {0}, new byte[] {0, 1, 2}, new byte[] {5, 9})) {
      failure(write(List.of(h, new Chunk("IDAT", zip(samples)), end)), TextureFormatException.Reason.MALFORMED);
    }
  }

  @Test void invalidDimensionsAndExcessInflationStayWithinBothAllocationBudgets() throws Exception {
    var over = new Chunk("IHDR", header(32769, 1, 8, 0, 0));
    var end = new Chunk("IEND", new byte[0]);
    byte[] dimensions = write(List.of(over, new Chunk("IDAT", new byte[] {1}), end));
    byte[] excess = write(List.of(new Chunk("IHDR", header(1, 1, 8, 0, 0)),
        new Chunk("IDAT", zip(new byte[4 * 1024 * 1024])), end));
    byte[] oneRow = write(List.of(new Chunk("IHDR", header(16384, 16384, 8, 6, 0)),
        new Chunk("IDAT", zip(new byte[1 + 16384 * 4])), end));
    assertTrue(oneRow.length < 256);
    var bean = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    assertTrue(bean.isThreadAllocatedMemorySupported());
    bean.setThreadAllocatedMemoryEnabled(true);
    for (var data : List.of(dimensions, excess, oneRow)) {
      AtomicLong bytes = new AtomicLong();
      try (var arena = Arena.ofConfined()) {
        SegmentAllocator allocator = (size, align) -> {
          bytes.addAndGet(size);
          throw new AssertionError("Invalid image requested " + size + " pixel bytes");
        };
        var options = new DecodeOptions(DecodeLimits.DEFAULT, Optional.empty(), allocator);
        assertThrows(TextureFormatException.class, () -> decode(data, options)); // warm class loading
        long tid = Thread.currentThread().threadId();
        long start = bean.getThreadAllocatedBytes(tid);
        TextureFormatException error = null;
        try { decode(data, options); } catch (TextureFormatException e) { error = e; }
        long heap = bean.getThreadAllocatedBytes(tid) - start;
        assertNotNull(error);
        assertEquals(data == dimensions ? TextureFormatException.Reason.LIMIT_EXCEEDED
            : TextureFormatException.Reason.MALFORMED, error.reason());
        if (data == excess) {
          assertTrue(error.getMessage().contains("2 scanline bytes by at least 1 observed byte"));
        }
        assertEquals(0, bytes.get(), "pixel allocation must follow validation");
        assertTrue(heap >= 0 && heap < (1L << 20) + data.length, "heap bytes " + heap);
      }
    }
  }
}
