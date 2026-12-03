package drawing;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/domains.mdx: the health check a strict filter fails. */
class HealthTest {
  static Domain<Integer> roundLotsByFilter() {
    return integers().atLeast(1).atMost(10_000).filter(quantity -> quantity % 100 == 0);
  }

  @Tag("failing")
  // snippet: health-round-lots
  @Test
  void aRoundLotIsAWholeNumberOfHundreds() {
    forAll(roundLotsByFilter()).check(lot -> assertEquals(0, lot % 100));
  }

  // end snippet

  // snippet: health-allowed
  @Test
  void aRoundLotByFilterIsAWholeNumberOfHundreds() {
    forAll(roundLotsByFilter())
        .allow("filter", "this page shows the filter's cost")
        .check(lot -> assertEquals(0, lot % 100));
  }
  // end snippet
}
