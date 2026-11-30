package patterns;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/patterns/conservation.mdx. */
class ConservationTest {
  @Tag("failing")
  // snippet: conservation
  @Test
  void splittingABillKeepsEveryCent() {
    forAll(longs().atLeast(0).atMost(100_000), integers().atLeast(1).atMost(12))
        .check(
            (totalInCents, people) -> {
              var shares = Bill.split(totalInCents, people);
              long paid = shares.stream().mapToLong(Long::longValue).sum();

              assertEquals(totalInCents, paid);
            });
  }

  // end snippet
}
