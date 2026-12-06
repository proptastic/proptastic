package testfirst.agent;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The first property and its stub, as a coding agent reads the failure. */
class PagesTest {
  /** PROPTASTIC_AGENT=1, as an agent's environment sets it. */
  @Tag("failing")
  @Test
  void everyItemHasAPlace() {
    System.setProperty("proptastic.agent", "1");
    try {
      forAll(integers().atLeast(0), integers().atLeast(1))
          .check(
              (items, perPage) -> {
                int pages = Pages.count(items, perPage);
                long places = (long) pages * perPage;
                assertThat(places).isGreaterThanOrEqualTo(items);
              });
    } finally {
      System.clearProperty("proptastic.agent");
    }
  }
}
