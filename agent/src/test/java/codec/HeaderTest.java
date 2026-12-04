package codec;

import static io.proptastic.Proptastic.bytes;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.bounds.Bounds.atLeast;
import static io.proptastic.bounds.Bounds.atMost;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.Domain;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

/**
 * The header reader's properties: any bytes, which random tries pass and a guided search breaks,
 * and headers built whole, which random tries break at once. The fuzzing page's, and proptastic
 * fuzz's own docs'.
 */
public class HeaderTest {
  // snippet: fuzzing-property
  @Test
  public void anyBytesReadAsAHeaderOrNone() {
    forAll(bytes().ofSize(atLeast(6), atMost(12))).check(HeaderReader::read);
  }

  // end snippet

  @Test
  public void aShortHeaderIsNone() {
    forAll(bytes().ofSize(atMost(5)))
        .check(bytes -> assertTrue(HeaderReader.read(bytes).isEmpty()));
  }

  // snippet: fuzzing-headers
  /** Headers built whole: the magic bytes, then any count and size. */
  static Domain<byte[]> headers() {
    return bytes().ofSize(2).map(HeaderTest::afterTheMagic);
  }

  private static byte[] afterTheMagic(byte[] rest) {
    var header = HexFormat.of().parseHex("cafebabe0000");
    header[4] = rest[0];
    header[5] = rest[1];
    return header;
  }

  @Test
  public void anyHeaderReadsOrNone() {
    forAll(headers()).check(HeaderReader::read);
  }

  // end snippet
}
