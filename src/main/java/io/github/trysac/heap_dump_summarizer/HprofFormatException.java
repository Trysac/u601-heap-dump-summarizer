package io.github.trysac.heap_dump_summarizer;

/** Thrown when a file is not a valid HPROF heap dump. */
public final class HprofFormatException extends IllegalArgumentException {
  private static final long serialVersionUID = 1L;

  /** Stable machine-readable error code. */
  public static final String CODE = "HPROF_FORMAT";

  private final int tag;
  private final long offset;

  /**
   * Creates the exception.
   *
   * @param message a short description, never file contents
   * @param tag the offending record tag, or -1 when none applies
   * @param offset the file offset of the problem
   */
  public HprofFormatException(String message, int tag, long offset) {
    super(message);
    this.tag = tag;
    this.offset = offset;
  }

  /**
   * Returns the machine-readable error code.
   *
   * @return {@link #CODE}
   */
  public String code() {
    return CODE;
  }

  /**
   * Returns the offending record tag.
   *
   * @return the tag, or -1
   */
  public int tag() {
    return tag;
  }

  /**
   * Returns the file offset of the problem.
   *
   * @return the offset in bytes
   */
  public long offset() {
    return offset;
  }
}
