package patterns;

import static io.proptastic.Proptastic.*;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import patterns.Tasks.Email;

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
  void emailsAreEqualAsTheyHash() {
    var emails = strings().from(LETTERS, DIGITS, "@.").map(Email::new);
    forAll(emails).checkEquals();
  }

  // end snippet
}
