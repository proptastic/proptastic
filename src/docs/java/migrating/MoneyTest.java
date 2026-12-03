package migrating;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** docs/guides/from-example-tests.mdx, before and after. */
class MoneyTest {
  // snippet: money-examples
  @ParameterizedTest
  @CsvSource({"150, 1.50", "1099, 10.99", "99, 0.99"})
  void formatsAPrice(long cents, String shown) {
    assertEquals(shown, Money.format(cents));
  }

  // end snippet

  @Tag("failing")
  // snippet: money-property
  @Test
  void aPriceReadsBackAsItsCents() {
    forAll(longs().atLeast(0).atMost(1_000_000))
        .example(150L)
        .example(1_099L)
        .example(99L)
        .check(cents -> assertEquals(cents, Money.parse(Money.format(cents))));
  }

  // end snippet

}
