package codec;

import java.util.Optional;

// snippet: fuzzing-reader
/** Reads a file's header: CA FE BA BE, a count of blocks, and their size. */
public final class HeaderReader {
  /** The bytes every file starts with. */
  private static final int[] MAGIC = {0xCA, 0xFE, 0xBA, 0xBE};

  private HeaderReader() {}

  /** The header {@code bytes} start with, or none when they don't. */
  public static Optional<Header> read(byte[] bytes) {
    if (bytes.length < 6) {
      return Optional.empty();
    }
    for (int at = 0; at < MAGIC.length; at++) {
      if (Byte.toUnsignedInt(bytes[at]) != MAGIC[at]) {
        return Optional.empty();
      }
    }
    int blocks = Byte.toUnsignedInt(bytes[4]);
    int size = Byte.toUnsignedInt(bytes[5]);
    return Optional.of(new Header(blocks, size / blocks));
  }
}
// end snippet
