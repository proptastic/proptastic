package testfirst.stub;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The first property, written before the code: the stub fails it. */
class PagesTest {
  @Tag("failing")
  // snippet: test-first-every-item
  @Test
  void everyItemHasAPlace() {
    forAll(integers().atLeast(0), integers().atLeast(1))
        .check(
            (items, perPage) -> {
              int pages = Pages.count(items, perPage);
              long places = (long) pages * perPage;
              assertThat(places).isGreaterThanOrEqualTo(items);
            });
  }
  // end snippet
}
