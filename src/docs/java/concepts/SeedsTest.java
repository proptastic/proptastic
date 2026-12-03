package concepts;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/concepts/seeds-and-replay.mdx: a seed refused, and a rerun line in the CLI's words. */
class SeedsTest {
  /** PROPTASTIC_SEED=12345, a seed written in decimal. */
  @Tag("failing")
  @Test
  void aDecimalSeed() {
    var seed = System.getProperty("proptastic.seed");
    System.setProperty("proptastic.seed", "12345");
    try {
      forAll(integers()).check(number -> assertThat(Math.abs((long) number)).isNotNegative());
    } finally {
      if (seed == null) {
        System.clearProperty("proptastic.seed");
      } else {
        System.setProperty("proptastic.seed", seed);
      }
    }
  }

  /** PROPTASTIC_COMMANDS=proptastic, which the CLI sets on every build it starts. */
  // This calls the page's property, not a copy: the rerun line names the test that ran, and its
  // random stream is keyed on that name.
  @SuppressWarnings("JUnitMethodInvoked")
  @Tag("failing")
  @Test
  void rerunWithTheCli() {
    System.setProperty("proptastic.commands", "proptastic");
    try {
      new PinsTest().aBasketCostsUnderAThousand();
    } finally {
      System.clearProperty("proptastic.commands");
    }
  }
}
