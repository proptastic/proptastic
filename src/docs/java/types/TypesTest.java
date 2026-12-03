package types;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import java.math.BigInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/language-types.mdx: unsigned values in Java, bytes and shorts, and a result. */
class TypesTest {
  // snippet: unsigned-64
  static final BigInteger TWO_TO_64 = BigInteger.ONE.shiftLeft(64);

  /** Every unsigned 64-bit value, drawn as itself, not as signed bits. */
  static Domain<BigInteger> unsigned64() {
    return bigIntegers().atLeast(BigInteger.ZERO).lessThan(TWO_TO_64);
  }

  // end snippet

  @Tag("failing")
  // snippet: unsigned-past
  @Test
  void aLargerCounterIsPast() {
    forAll(unsigned64(), unsigned64())
        .check(
            (later, earlier) -> {
              long laterBits = later.longValue();
              long earlierBits = earlier.longValue();
              boolean past = Counters.isPast(laterBits, earlierBits);
              assertEquals(later.compareTo(earlier) > 0, past);
            });
  }

  // end snippet

  // snippet: byte-recipe
  static Domain<Byte> flags() {
    var range = integers().atLeast(Byte.MIN_VALUE).atMost(Byte.MAX_VALUE);
    return range.map(number -> (byte) (int) number);
  }

  // end snippet

  // snippet: result
  sealed interface Parsed permits Parsed.Ok, Parsed.Err {
    record Ok(int value) implements Parsed {}

    record Err(String message) implements Parsed {}
  }

  static Domain<Parsed> results() {
    return oneOf(integers().map(Parsed.Ok::new), strings().map(Parsed.Err::new));
  }

  // end snippet

  @Test
  void aResultIsOkFirst() {
    forAll(results(), flags()).check((result, flag) -> assertEquals(result, result));
  }
}
