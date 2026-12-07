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
    orderLaws(integers(), Tasks.BY_PRIORITY).check();
  }

  // end snippet

  @Tag("failing")
  // snippet: equality-laws
  @Test
  void emailsAreEqualAsTheyHash() {
    var emails = elements("ada@example.com", "Ada@example.com").map(Email::new);
    equalityLaws(emails).check();
  }

  // end snippet
}
