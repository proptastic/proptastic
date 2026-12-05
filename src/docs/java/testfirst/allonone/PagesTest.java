package testfirst.allonone;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** One page an item passes the first property, and fails the second. */
class PagesTest {
  @Test
  void everyItemHasAPlace() {
    forAll(integers().atLeast(0), integers().atLeast(1))
        .example(/* items */ 1, /* perPage */ 1)
        .example(/* items */ 2, /* perPage */ 1)
        .check(
            (items, perPage) -> {
              int pages = Pages.count(items, perPage);
              long places = (long) pages * perPage;
              assertThat(places).isGreaterThanOrEqualTo(items);
            });
  }

  @Tag("failing")
  // snippet: test-first-last-page
  @Test
  void theLastPageIsNeverEmpty() {
    forAll(integers().atLeast(0), integers().atLeast(1))
        .check(
            (items, perPage) -> {
              int pages = Pages.count(items, perPage);
              long beforeTheLast = (long) (pages - 1) * perPage;
              assertThat(beforeTheLast).isLessThan(items);
            });
  }
  // end snippet
}
