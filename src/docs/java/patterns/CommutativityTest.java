package patterns;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/patterns/commutativity.mdx. */
class CommutativityTest {
  @Tag("failing")
  // snippet: commutativity
  @Test
  void combiningBasketsInEitherOrderAgrees() {
    forAll(baskets(), baskets())
        .check(
            (mine, yours) -> {
              var oneWay = Baskets.combine(mine, yours);
              var otherWay = Baskets.combine(yours, mine);
              assertEquals(oneWay, otherWay);
            });
  }

  static Domain<Map<String, Integer>> baskets() {
    return maps(elements("apple", "pear"), integers().atLeast(1).atMost(9));
  }

  // end snippet
}
