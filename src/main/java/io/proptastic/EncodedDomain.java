package io.proptastic;

import java.util.Base64;
import java.util.HexFormat;

/// Byte strings drawn as text, base64 or hex: `bytes().inBase64()`. The text is always the bytes'
/// canonical encoding; [#nonCanonical] draws what a strict decoder must refuse.
public final class EncodedDomain extends Domain<String> {
  private final BytesDomain bytes;
  private final Encoding encoding;

  private EncodedDomain(BytesDomain bytes, Encoding encoding) {
    this.bytes = bytes;
    this.encoding = encoding;
  }

  static EncodedDomain base64(BytesDomain bytes, Base64.Encoder encoder) {
    return new EncodedDomain(bytes, new Base64Text(encoder));
  }

  static EncodedDomain hex(BytesDomain bytes) {
    return new EncodedDomain(bytes, new HexText());
  }

  /// Text a strict decoder must refuse, made from drawn bytes: in base64, non-zero pad bits where
  /// the last group has them, padding that's wrong, short or there when the encoder writes none, or
  /// a group cut off after its first character, such as `A` or `A=`, too few bits for a byte; in
  /// hex, a digit too many. Many decoders accept some of it, which is the point: a signature or a
  /// hash over the text then differs for the same bytes.
  ///
  /// ```java
  /// forAll(bytes().inBase64().nonCanonical()).check(text -> {
  ///   try {
  ///     var decoded = Base64.getDecoder().decode(text);
  ///     assertNotEquals(text, Base64.getEncoder().encodeToString(decoded));
  ///   } catch (IllegalArgumentException refused) {
  ///     classify(true, "refused");
  ///   }
  /// });
  /// ```
  public Domain<String> nonCanonical() {
    return Domain.of(
        "nonCanonical(" + shape() + ")", source -> encoding.malformed(source.draw(bytes), source));
  }

  @Override
  String shape() {
    return encoding.name() + "(" + bytes.shape() + ")";
  }

  @Override
  String drawFrom(Source source) {
    return encoding.encode(source.draw(bytes), source);
  }

  /// How bytes become text, and text no encoder writes.
  private sealed interface Encoding permits Base64Text, HexText {
    String name();

    String encode(byte[] bytes, Source source);

    String malformed(byte[] bytes, Source source);
  }

  /// Base64 by a given encoder, with its alphabet and padding found by encoding probes.
  private record Base64Text(Base64.Encoder encoder) implements Encoding {
    @Override
    public String name() {
      return "inBase64";
    }

    @Override
    public String encode(byte[] bytes, Source source) {
      return encoder.encodeToString(bytes);
    }

    @Override
    public String malformed(byte[] bytes, Source source) {
      var text = encoder.encodeToString(bytes);
      int left = bytes.length % 3;
      // Pad bits first, then padding, then a group cut off: a saved choice keeps its meaning.
      long wrong = left == 0 ? source.even(1) + 1 : source.even(2);
      if (wrong == 0) {
        return withPadBits(text, left);
      }
      return wrong == 1 ? wrongPadding(text, left) : cutOff(text, left, source);
    }

    /// The last character of the last group with its first unused bit set.
    private String withPadBits(String text, int left) {
      var alphabet = alphabet();
      int end = text.indexOf('=') < 0 ? text.length() : text.indexOf('=');
      int last = alphabet.indexOf(text.charAt(end - 1));
      int bit = left == 1 ? 0b001000 : 0b000010;
      return text.substring(0, end - 1) + alphabet.charAt(last | bit) + text.substring(end);
    }

    /// Padding short by one, or one where the encoder writes none.
    private String wrongPadding(String text, int left) {
      if (text.endsWith("=")) {
        return text.substring(0, text.length() - 1);
      }
      return left == 0 ? text + "=" : text + "=".repeat(left == 1 ? 1 : 2);
    }

    /// The last group's first character alone, or one more character after whole groups, then no
    /// padding, one `=`, or the three that fill the group.
    private String cutOff(String text, int left, Source source) {
      var digits = text.replace("=", "");
      var cut = left == 0 ? digits + "A" : digits.substring(0, digits.length() - left);
      long padding = source.even(2);
      return cut + "=".repeat(padding == 2 ? 3 : (int) padding);
    }

    /// The encoder's alphabet, in index order: standard, or URL-safe.
    private String alphabet() {
      var standard = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
      var probe = encoder.encodeToString(new byte[] {(byte) 0xFB, (byte) 0xFF});
      return probe.startsWith("-") ? standard.replace('+', '-').replace('/', '_') : standard;
    }
  }

  /// Hex, two digits a byte, lower case or upper, lower the simplest.
  private record HexText() implements Encoding {
    @Override
    public String name() {
      return "inHex";
    }

    @Override
    public String encode(byte[] bytes, Source source) {
      var lower = HexFormat.of().formatHex(bytes);
      return source.flag(0.5) ? lower.toUpperCase(java.util.Locale.ROOT) : lower;
    }

    @Override
    public String malformed(byte[] bytes, Source source) {
      return encode(bytes, source) + "0";
    }
  }
}
