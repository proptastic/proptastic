package testfirst.refactored;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The refactor done right: both properties pass. */
class PagesTest {
  @Test
  void everyItemHasAPlace() {
    forAll(integers().atLeast(0), integers().atLeast(1))
        .example(/* items */ 1, /* perPage */ 1)
        .example(/* items */ 2, /* perPage */ 1)
        .example(/* items */ 1, /* perPage */ 2)
        .example(/* items */ 2079502383, /* perPage */ 67981266)
        .check(
            (items, perPage) -> {
              int pages = Pages.count(items, perPage);
              long places = (long) pages * perPage;
              assertThat(places).isGreaterThanOrEqualTo(items);
            });
  }

  // snippet: test-first-refactored-last-page
  @Test
  void theLastPageIsNeverEmpty() {
    forAll(integers().atLeast(0), integers().atLeast(1))
        .example(/* items */ 2, /* perPage */ 2)
        .example(/* items */ 0, /* perPage */ 2)
        .check(
            (items, perPage) -> {
              int pages = Pages.count(items, perPage);
              long beforeTheLast = (long) (pages - 1) * perPage;
              assertThat(beforeTheLast).isLessThan(items);
            });
  }
  // end snippet
}
