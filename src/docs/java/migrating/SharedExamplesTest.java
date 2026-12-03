package migrating;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

/** docs/guides/from-example-tests.mdx: one list of amounts, read by both kinds of test. */
@Tag("failing")
class SharedExamplesTest {
  // snippet: money-shared
  static final List<Long> amounts = List.of(150L, 1_099L, 99L);

  @ParameterizedTest
  @FieldSource("amounts")
  void showsTwoDecimals(long cents) {
    assertTrue(Money.format(cents).matches("[0-9]+[.][0-9]{2}"));
  }

  @Test
  void anyAmountReadsBack() {
    forAll(longs().atLeast(0).atMost(1_000_000))
        .examples(amounts)
        .check(cents -> assertEquals(cents, Money.parse(Money.format(cents))));
  }
  // end snippet
}
