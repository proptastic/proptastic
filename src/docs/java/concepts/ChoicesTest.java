package concepts;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/concepts/domains-and-choices.mdx: a value, and the choices it was drawn from. */
class ChoicesTest {
  static int total(List<Integer> digits) {
    return digits.stream().mapToInt(Integer::intValue).sum();
  }

  @Tag("failing")
  // snippet: choices-digits
  @Test
  void digitsAddUpToUnderTen() {
    forAll(lists(integers().atLeast(0).atMost(9)))
        .check(digits -> assertThat(total(digits)).isLessThan(10));
  }
  // end snippet
}
