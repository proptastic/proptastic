package agents;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/agents/index.mdx: a failure as a coding agent reads it, with PROPTASTIC_AGENT=1. */
class AgentTest {
  /** Sorts by way of a set, which drops a repeated value. */
  static List<Integer> sort(List<Integer> xs) {
    return new ArrayList<>(new TreeSet<>(xs));
  }

  /** PROPTASTIC_AGENT=1, as an agent's environment sets it. */
  @Tag("failing")
  @Test
  void sortKeepsSize() {
    System.setProperty("proptastic.agent", "1");
    try {
      forAll(lists(integers())).check(xs -> assertEquals(xs.size(), sort(xs).size()));
    } finally {
      System.clearProperty("proptastic.agent");
    }
  }
}
