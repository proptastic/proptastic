package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Bug;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntUnaryOperator;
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
        .check(xs -> {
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
    assertTrue(
        failed
            .getMessage()
            .startsWith("↳ assertTrue(xs.size() < 3, \"too long\")   SameBugTest.java:"),
        failed.getMessage());
    assertTrue(failed.getMessage().lines().toList().get(1).startsWith("too long"));
    assertEquals(
        "  shrunk counterexample: xs = [_, _, _]", failed.report().lines().toList().get(1));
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
  void onlyTheJvmsOwnTypesComeWithoutATraceAsTheSameBug() {
    var outOfBounds = bug(() -> fail(new ArrayIndexOutOfBoundsException("Index 12 out of bounds")));
    // as the JIT throws it: no message, no stack
    assertTrue(outOfBounds.same(bug(() -> fail(traceless(new ArrayIndexOutOfBoundsException())))));
    assertTrue(bug(() -> fail(traceless(new ArrayIndexOutOfBoundsException()))).same(outOfBounds));
    // another type is still another bug
    assertFalse(outOfBounds.same(bug(() -> fail(traceless(new NullPointerException())))));
    // a type the JVM never throws so is compared as ever
    var illegal = bug(() -> fail(new IllegalStateException("closed")));
    assertFalse(illegal.same(bug(() -> fail(traceless(new IllegalStateException())))));
  }

  private static RuntimeException traceless(RuntimeException thrown) {
    thrown.setStackTrace(new StackTraceElement[0]);
    return thrown;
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
    assertEquals("  shrunk counterexample: xs = [_, _]", failed.report().lines().toList().get(1));
  }

  /**
   * The JIT's fast throw: once HotSpot has compiled a place that throws often, it throws a
   * preallocated exception with no message or stack. The first failure here carries its trace; then
   * the place is thrown from until the JIT compiles it so, and every smaller input fails with
   * nothing but the type. Shrinking still reaches the smallest, under every seed, each with a place
   * the JIT hasn't seen. Under the JVM's own flags, as a project's tests run.
   */
  @Test
  void aFailureTheJitThrowsWithoutItsTraceIsTheSameBug() {
    for (long run = 1; run <= 5; run++) {
      long seed = run;
      var site = freshSite();
      var omitted = new int[1];
      var warmed = new boolean[1];
      var failed =
          assertThrows(
              PropertyFailure.class,
              () ->
                  forAll(integers().atLeast(0).atMost(1_000_000))
                      .seed(seed)
                      .check(index -> {
                        try {
                          var unused = site.applyAsInt(index);
                        } catch (ArrayIndexOutOfBoundsException e) {
                          if (!warmed[0]) {
                            warm(site);
                            warmed[0] = true;
                          } else if (e.getStackTrace().length == 0) {
                            omitted[0]++;
                          }
                          throw e;
                        }
                      }));
      assertTrue(omitted[0] > 0, "the JIT never threw without the trace, seed " + seed);
      assertEquals(
          "  shrunk counterexample: index = 10",
          failed.report().lines().toList().get(1),
          "seed " + seed);
    }
  }

  /**
   * When the smallest input's failure comes from the JIT with nothing but its type, the report
   * keeps the message and the trace of the latest failure of that bug that had them, so it still
   * says what failed and where.
   */
  @Test
  void aFailureTheJitThrowsWithoutItsTraceKeepsTheLastTrace() {
    var site = freshSite();
    var warmed = new boolean[1];
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers().atLeast(0).atMost(1_000_000))
                    .seed(1)
                    .check(index -> {
                      try {
                        var unused = site.applyAsInt(index);
                      } catch (ArrayIndexOutOfBoundsException e) {
                        if (!warmed[0]) {
                          warm(site);
                          warmed[0] = true;
                        }
                        throw e;
                      }
                    }));
    var cause = failed.getCause();
    assertInstanceOf(ArrayIndexOutOfBoundsException.class, cause);
    assertTrue(cause.getStackTrace().length > 0, "the trace was dropped");
    assertTrue(
        failed
            .getMessage()
            .matches(
                "(?s)↳ return TABLE\\[index\\]   SameBugTest.java:\\d+\n"
                    + "ArrayIndexOutOfBoundsException: Index .*"),
        failed.getMessage());
    assertEquals(
        "SameBugTest$Hot", cause.getStackTrace()[0].getClassName().replaceAll(".*\\.", ""));
    assertEquals("  shrunk counterexample: index = 10", failed.report().lines().toList().get(1));
  }

  /**
   * Shrinking keeps the latest failure of the bug that had a message and a stack: when the smallest
   * input's failure comes bare, the report is that one, not the first failure found.
   */
  @Test
  void aBareSmallestFailureIsReportedAsTheLatestThatHadATrace() {
    var messages = new ArrayList<String>();
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers().atLeast(0).atMost(1_000_000))
                    .seed(1)
                    .check(index -> {
                      if (index == 10) {
                        throw traceless(new ArithmeticException());
                      }
                      if (index > 10) {
                        var message = "past the end: " + index;
                        messages.add(message);
                        throw new ArithmeticException(message);
                      }
                    }));
    assertEquals("  shrunk counterexample: index = 10", failed.report().lines().toList().get(1));
    var reported = failed.getCause().getMessage();
    assertTrue(messages.contains(reported), reported);
    assertNotEquals(messages.get(0), reported);
  }

  /** Only a failure with neither a message nor a stack is bare: one with a stack is shown as is. */
  @Test
  void aSmallestFailureWithAStackButNoMessageIsReportedAsItIs() {
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers().atLeast(0).atMost(1_000_000))
                    .seed(1)
                    .check(index -> {
                      if (index >= 10) {
                        throw pastTheEnd(index);
                      }
                    }));
    assertEquals("  shrunk counterexample: index = 10", failed.report().lines().toList().get(1));
    assertNull(failed.getCause().getMessage());
    assertTrue(failed.getCause().getStackTrace().length > 0);
  }

  /**
   * A row of ten numbers is longer than any run of choices deleted without knowing where a draw
   * ends. The failure found is run again to learn that, so the first row goes whole, though nothing
   * between the two rows and the second alone fails.
   */
  @Test
  void aLongRowIsDeletedWholeThoughNothingInBetweenFails() {
    var found = new ArrayList<List<List<Integer>>>();
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(lists(lists(integers().atLeast(0).atMost(99)).ofSize(10)))
                    .seed(1)
                    .check(rows -> {
                      if (found.isEmpty() && rows.size() == 2) {
                        found.add(rows);
                      }
                      for (var both : found) {
                        assertFalse(rows.equals(both) || rows.equals(both.subList(1, 2)));
                      }
                    }));
    assertEquals("rows = " + found.get(0).subList(1, 2), failed.input());
  }

  /** The same bug from the same place: at the end itself, without a message. */
  private static ArithmeticException pastTheEnd(int index) {
    return new ArithmeticException(index == 10 ? null : "past the end: " + index);
  }

  /** Throws from {@code site} until the JIT throws there without the trace. */
  private static void warm(IntUnaryOperator site) {
    for (int tries = 0; tries < 10_000_000; tries++) {
      try {
        var unused = site.applyAsInt(10 + (tries & 7));
      } catch (ArrayIndexOutOfBoundsException e) {
        if (e.getStackTrace().length == 0) {
          return;
        }
      }
    }
    throw new AssertionError("the JIT never threw without the trace");
  }

  /** A copy of {@link Hot} of its own, which the JIT hasn't compiled. */
  private static IntUnaryOperator freshSite() {
    var name = Hot.class.getName();
    byte[] bytes;
    try (var in =
        Objects.requireNonNull(SameBugTest.class.getResourceAsStream("SameBugTest$Hot.class"))) {
      bytes = in.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    var loader =
        new ClassLoader(SameBugTest.class.getClassLoader()) {
          @Override
          protected Class<?> loadClass(String className, boolean resolve)
              throws ClassNotFoundException {
            if (!className.equals(name)) {
              return super.loadClass(className, resolve);
            }
            synchronized (getClassLoadingLock(className)) {
              var loaded = findLoadedClass(className);
              return loaded != null ? loaded : defineClass(className, bytes, 0, bytes.length);
            }
          }
        };
    try {
      return (IntUnaryOperator) loader.loadClass(name).getDeclaredConstructor().newInstance();
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  /** A place that throws an index out of bounds for any index from 10. */
  public static final class Hot implements IntUnaryOperator {
    private static final int[] TABLE = new int[10];

    @Override
    public int applyAsInt(int index) {
      return TABLE[index];
    }
  }
}
