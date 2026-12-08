package patterns;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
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

  @Tag("failing")
  // snippet: time-round-trip
  @Test
  void aTimeReadsBackAsItWasWritten() {
    forAll(times().every(Duration.ofMinutes(1)))
        .check(time -> assertEquals(time, Stamps.readTime(Stamps.time(time))));
  }

  // end snippet

  @Tag("failing")
  // snippet: date-round-trip
  @Test
  void aDateReadsBackAsItWasWritten() {
    forAll(dates())
        .check(
            date -> {
              var text = Stamps.date(date);
              assertEquals(date, Stamps.readDate(text));
            });
  }

  // end snippet
}
