package testfirst.roundup;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Rounding up by adding first overflows, and the first property finds it. */
class PagesTest {
  @Tag("failing")
  @Test
  void everyItemHasAPlace() {
    forAll(integers().atLeast(0), integers().atLeast(1))
        .example(/* items */ 1, /* perPage */ 1)
        .example(/* items */ 2, /* perPage */ 1)
        .example(/* items */ 1, /* perPage */ 2)
        .check(
            (items, perPage) -> {
              int pages = Pages.count(items, perPage);
              long places = (long) pages * perPage;
              assertThat(places).isGreaterThanOrEqualTo(items);
            });
  }

  @Test
  void theLastPageIsNeverEmpty() {
    forAll(integers().atLeast(0), integers().atLeast(1))
        .example(/* items */ 2, /* perPage */ 2)
        .check(
            (items, perPage) -> {
              int pages = Pages.count(items, perPage);
              long beforeTheLast = (long) (pages - 1) * perPage;
              assertThat(beforeTheLast).isLessThan(items);
            });
  }
}
