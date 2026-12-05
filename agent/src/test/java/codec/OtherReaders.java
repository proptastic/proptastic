package codec;

import java.nio.ByteBuffer;

/**
 * The same reader, its magic compared two other ways, which the fuzzing page's searches show a
 * search can't climb today: as signed bytes, and as one int.
 */
public final class OtherReaders {
  private OtherReaders() {}

  // snippet: fuzzing-signed
  /** The magic compared byte by byte, as Java compares a byte: signed. */
  public static int blockSizeSigned(byte[] bytes) {
    if (bytes.length < 6) {
      return -1;
    }
    if (bytes[0] != (byte) 0xCA
        || bytes[1] != (byte) 0xFE
        || bytes[2] != (byte) 0xBA
        || bytes[3] != (byte) 0xBE) {
      return -1;
    }
    return Byte.toUnsignedInt(bytes[5]) / Byte.toUnsignedInt(bytes[4]);
  }

  // end snippet

  // snippet: fuzzing-whole
  /** The magic read as one int, and compared at once. */
  public static int blockSizeWhole(byte[] bytes) {
    if (bytes.length < 6 || ByteBuffer.wrap(bytes).getInt() != 0xCAFEBABE) {
      return -1;
    }
    return Byte.toUnsignedInt(bytes[5]) / Byte.toUnsignedInt(bytes[4]);
  }

  // end snippet
}
