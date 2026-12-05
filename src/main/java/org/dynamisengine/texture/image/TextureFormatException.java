package org.dynamisengine.texture.image;

import java.io.IOException;

/** A source image or container could not be interpreted. */
public final class TextureFormatException extends IOException {
  private static final long serialVersionUID = 1L;

  /** Classification suitable for caller error handling. */
  public enum Reason {
    /** Input violates its format specification. */
    MALFORMED,
    /** Recognized feature or format outside supported scope. */
    UNSUPPORTED,
    /** A configured resource ceiling was exceeded. */
    LIMIT_EXCEEDED
  }

  /** Machine-readable failure category. */
  private final Reason reason;
  /** Supplied source identifier. */
  private final String source;
  /** File position where the failure was detected. */
  private final long offset;

  /** Describes a failure at a source position.
   *
   * @param reason category
   * @param source source name
   * @param offset byte offset, or -1 if unavailable
   * @param detail explanation
   */
  public TextureFormatException(Reason reason, String source, long offset, String detail) {
    super(source + (offset < 0 ? "" : " at byte " + offset) + ": " + detail);
    this.reason = reason;
    this.source = source;
    this.offset = offset;
  }

  /** {@return failure category} */
  public Reason reason() {
    return reason;
  }

  /** {@return source name} */
  public String source() {
    return source;
  }

  /** {@return zero-based byte offset, or -1 if unknown} */
  public long offset() {
    return offset;
  }
}
