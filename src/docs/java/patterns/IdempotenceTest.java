package patterns;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/patterns/idempotence.mdx. */
class IdempotenceTest {
  @Tag("failing")
  // snippet: idempotence
  @Test
  void tidyingTwiceIsTidyingOnce() {
    forAll(names())
        .check(
            name -> {
              String once = Names.tidy(name);
              String twice = Names.tidy(once);

              assertEquals(once, twice);
            });
  }

  // end snippet

  // snippet: names
  /** Names as people type them: words, with any number of spaces around them. */
  static Domain<String> names() {
    return lists(elements("Ada", " ", "Lovelace"))
        .ofSize(atMost(12))
        .map(parts -> String.join("", parts));
  }

  // end snippet
}
