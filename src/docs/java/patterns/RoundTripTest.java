package patterns;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/patterns/round-trip.mdx. */
class RoundTripTest {
  @Tag("failing")
  // snippet: round-trip
  @Test
  void parsingUndoesFormatting() {
    forAll(integers().atLeast(0).atMost(1_000_000))
        .check(cents -> assertEquals(cents, Money.parse(Money.format(cents))));
  }

  // end snippet
}
