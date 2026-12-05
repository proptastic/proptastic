package testfirst.refactor;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The refactor checked against the code it replaces, which it disagrees with at no items. */
class ReferenceTest {
  @Tag("failing")
  // snippet: test-first-agrees
  @Test
  void agreesWithTheCodeItReplaces() {
    forAll(integers().atLeast(0), integers().atLeast(1))
        .check(
            (items, perPage) -> {
              int before = PagesBefore.count(items, perPage);
              assertThat(Pages.count(items, perPage)).isEqualTo(before);
            });
  }
  // end snippet
}
