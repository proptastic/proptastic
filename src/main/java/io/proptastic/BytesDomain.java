package io.proptastic;

import io.proptastic.core.Spans;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/// Byte strings, `byte[]`s: `bytes().ofSize(atMost(64))`. Each byte from 0x00, the simplest, to
/// 0xFF, its ends drawn often; one try in 8 an edge: empty, all zero or all 0xFF, or the invalid
/// UTF-8 a decoder must refuse, an overlong `/`, an encoded surrogate, a cut sequence, a stray
/// continuation byte, the byte-order mark and a code point past U+10FFFF. A counterexample shrinks
/// toward the empty array, each byte toward 0 (decision 88). `.inBase64()` and `.inHex()` draw them
/// as text, encoded from the bytes, so a shrink stays canonical.
public final class BytesDomain extends SizedDomain<byte[], BytesDomain> {
  /// How often a byte string is one of its edges.
  private static final double EDGE = 1.0 / 8;

  private static final Whole BYTE = new Whole(0, 255);

  /// The invalid UTF-8 decoders must refuse, after the three drawn edges, in this order: an
  /// overlong `/`, the surrogate U+D800 encoded, a euro sign cut short, a stray continuation byte,
  /// the byte-order mark and a code point past U+10FFFF (decision 148).
  static final byte[][] FIXED = {
    {(byte) 0xC0, (byte) 0xAF},
    {(byte) 0xED, (byte) 0xA0, (byte) 0x80},
    {(byte) 0xE2, (byte) 0x82},
    {(byte) 0x80},
    {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF},
    {(byte) 0xF4, (byte) 0x90, (byte) 0x80, (byte) 0x80},
  };

  /// The fixed edges whose length the size bounds allow, in order.
  private final byte[][] fixed;

  BytesDomain(int min, int max, double average) {
    super(min, max, average);
    this.fixed =
        java.util.Arrays.stream(FIXED)
            .filter(edge -> edge.length >= min && edge.length <= max)
            .toArray(byte[][]::new);
  }

  @Override
  BytesDomain sized(int min, int max, double average) {
    return new BytesDomain(min, max, average);
  }

  @Override
  String shape() {
    return "bytes[" + min + "," + max + "]" + averaged(average);
  }

  @Override
  byte[] drawFrom(Source source) {
    int depth = source.sizing();
    int span = source.open(Spans.Label.BYTES);
    var bytes = bytes(source);
    source.close(span);
    source.sized(depth, Sizes.Kind.BYTES, bytes.length);
    return bytes;
  }

  private byte[] bytes(Source source) {
    int mark = source.mark();
    if (source.edge(EDGE)) {
      return edge(source, mark, edge(source, (int) source.even(2L + fixed.length)));
    }
    var out = new byte[max];
    int size = 0;
    while (true) {
      int flag = source.mark();
      if (!(size < min || (size < max && source.flag(more())))) {
        break;
      }
      int element = source.open(Spans.Label.ELEMENT, flag);
      out[size++] = (byte) BYTE.draw(source);
      source.close(element);
    }
    return Arrays.copyOf(out, size);
  }

  /// No edge, then each byte, past the least size each after a flag, then the end's flag.
  @Override
  long @Nullable [] plainChoices(byte[] bytes) {
    if (bytes.length < min || bytes.length > max) {
      return null;
    }
    var choices = new long[1 + bytes.length + (bytes.length - min) + 1];
    int at = 1;
    for (int index = 0; index < bytes.length; index++) {
      if (index >= min) {
        choices[at++] = 1;
      }
      choices[at++] = bytes[index] & 0xff;
    }
    return Arrays.copyOf(choices, bytes.length < max ? at + 1 : at);
  }

  /// The least size's empty or zero bytes, or a drawn size of all zero or all 0xFF.
  private byte[] edge(Source source, int kind) {
    if (kind > 2) {
      return fixed[kind - 3].clone();
    }
    if (kind == 0) {
      return new byte[min];
    }
    int size = min;
    while (size < max && source.flag(more())) {
      size++;
    }
    var out = new byte[size];
    Arrays.fill(out, kind == 1 ? (byte) 0 : (byte) 0xFF);
    return out;
  }

  /// The bytes as base64 text, as RFC 4648 writes it: the standard alphabet, padded. Each draw is
  /// the encoding of the bytes drawn, so shrinking shrinks the bytes and the text stays canonical.
  ///
  /// ```java
  /// forAll(bytes().inBase64())
  ///     .check(text -> assertDoesNotThrow(() -> Base64.getDecoder().decode(text)));
  /// ```
  public EncodedDomain inBase64() {
    return inBase64(Base64.getEncoder());
  }

  /// The bytes as text in the base64 your code speaks:
  /// `.inBase64(Base64.getUrlEncoder().withoutPadding())`.
  public EncodedDomain inBase64(Base64.Encoder encoder) {
    return EncodedDomain.base64(this, Objects.requireNonNull(encoder));
  }

  /// The bytes as hex text, two digits a byte, lower case or upper, lower the simplest.
  ///
  /// ```java
  /// forAll(bytes().inHex()).check(hex -> assertEquals(0, hex.length() % 2));
  /// ```
  public EncodedDomain inHex() {
    return EncodedDomain.hex(this);
  }
}
