package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Bug;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opentest4j.AssertionFailedError;

/**
 * The shrinker keeps the bug it was given: a smaller input that fails some other way is another
 * bug, and the report would show an input for a failure the person never saw.
 */
class SameBugTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
  }

  /**
   * Two bugs: a list of three or more fails the assertion, and a list of one throws. A random list
   * is usually long, so the first is found; deleting elements reaches a list of one, smaller, which
   * fails too, but as the second bug. The seed is one whose first failure is the long list, which
   * this test needs; under every seed tried, 0x5eed's list of one too, the shrinker keeps the bug
   * found.
   */
  private static void twoBugs() {
    forAll(lists(integers()))
        .seed(0x5eed1)
        .check(
            xs -> {
              assertTrue(xs.size() < 3, "too long");
              if (xs.size() == 1) {
                throw new IllegalStateException("one alone");
              }
            });
  }

  @Test
  void aPropertyWithTwoBugsShrinksTheOneFound() {
    var failed = assertThrows(PropertyFailure.class, SameBugTest::twoBugs);
    assertInstanceOf(AssertionFailedError.class, failed.getCause());
    assertTrue(failed.getMessage().startsWith("too long"), failed.getMessage());
    assertEquals(
        "  shrunk counterexample: xs = [0, 0, 0]", failed.report().lines().toList().get(1));
  }

  @Test
  void theSameBugIsTheSameTypeAndPlaceOrMessage() {
    var tooLong = bug(() -> assertTrue(false, "too long: 3"));
    // the same line, the same message but its numbers
    assertTrue(tooLong.same(bug(() -> assertTrue(false, "too long: 3"))));
    // another type is another bug, even with the same message
    assertFalse(tooLong.same(bug(() -> fail(new IllegalStateException("too long: 3")))));
    // another line with a message of the same shape is the same bug
    assertTrue(tooLong.same(bug(() -> assertTrue(false, "too long: 41"))));
    // another line and another message is another
    assertFalse(tooLong.same(bug(() -> assertTrue(false, "unsorted"))));
  }

  @Test
  void aMessagesShapeIgnoresTheValuesInIt() {
    assertEquals(
        "expected: <#> but was: <#>", Bug.shape("expected: <[1, 2]> but was: <[1, 2, 3]>"));
    assertEquals("no trade \"…\" at #", Bug.shape("no trade \"BUY\" at -42"));
    assertEquals("", Bug.shape(null));
  }

  private static void fail(RuntimeException thrown) {
    throw thrown;
  }

  private static Bug bug(Runnable failing) {
    try {
      failing.run();
    } catch (RuntimeException | AssertionError thrown) {
      return Bug.of(thrown, SameBugTest.class);
    }
    throw new AssertionError("didn't fail");
  }

  @Test
  void oneBugStillShrinksAllTheWay() {
    var failed =
        assertThrows(
            PropertyFailure.class,
            () -> forAll(lists(integers())).seed(3).check(xs -> assertTrue(xs.size() < 2)));
    assertEquals("  shrunk counterexample: xs = [0, 0]", failed.report().lines().toList().get(1));
  }
}
