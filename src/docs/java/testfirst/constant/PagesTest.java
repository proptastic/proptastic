package testfirst.constant;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A constant passes the pinned example, and the property draws the next input. */
class PagesTest {
  @Tag("failing")
  @Test
  void everyItemHasAPlace() {
    forAll(integers().atLeast(0), integers().atLeast(1))
        .example(/* items */ 1, /* perPage */ 1)
        .check(
            (items, perPage) -> {
              int pages = Pages.count(items, perPage);
              long places = (long) pages * perPage;
              assertThat(places).isGreaterThanOrEqualTo(items);
            });
  }
}
