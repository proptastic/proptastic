package patterns;

import static io.proptastic.Proptastic.*;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import patterns.Tasks.Identifier;

/** docs/patterns/laws.mdx. */
class LawsTest {
  @Tag("failing")
  // snippet: order-laws
  @Test
  void byPriorityIsAnOrder() {
    forAll(integers()).checkOrdering(Tasks.BY_PRIORITY);
  }

  // end snippet

  @Tag("failing")
  // snippet: equality-laws
  @Test
  void identifiersAreEqualAsTheyHash() {
    var identifiers = strings().from(LETTERS, DIGITS, "_-").map(Identifier::new);
    forAll(identifiers).checkEquals();
  }

  // end snippet
}
