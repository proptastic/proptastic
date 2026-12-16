package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The test a property is named for, by how each framework calls it. Each fixture runs on a thread
 * of its own, so only its frames are on the stack, as in its framework, and not this test's.
 */
class CallerTest {
  private static <T> T alone(Supplier<T> run) {
    var found = new AtomicReference<T>();
    var thread = new Thread(() -> found.set(run.get()));
    thread.start();
    try {
      thread.join();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
    return found.get();
  }

  @Test
  void aMarkedTestIsNamedByItsMethodAndRunByIt() {
    var caller = Caller.find();
    assertEquals(CallerTest.class, caller.type());
    assertEquals("aMarkedTestIsNamedByItsMethodAndRunByIt", caller.name());
    assertEquals("aMarkedTestIsNamedByItsMethodAndRunByIt()", caller.signature());
    assertEquals(Optional.of("aMarkedTestIsNamedByItsMethodAndRunByIt"), caller.selector());
  }

  /** JUnit's display name, shown beside the method's, which still keys the stream and the id. */
  @Test
  @DisplayName("sorting keeps every element")
  void keepsSizeNamed() {
    var caller = Caller.find();
    assertEquals("keepsSizeNamed", caller.name());
    assertEquals("keepsSizeNamed()", caller.signature());
    assertEquals("io.proptastic.core.CallerTest#keepsSizeNamed()", caller.id());
    assertEquals(Optional.of("sorting keeps every element"), caller.display());
    assertEquals("keepsSizeNamed (\"sorting keeps every element\")", caller.shown());
    assertEquals("CallerTest#keepsSizeNamed", caller.property());
  }

  /** A test with no display name of its own is shown by its method's name alone. */
  @Test
  void aTestWithoutADisplayNameIsShownByItsName() {
    var caller = Caller.find();
    assertEquals(Optional.empty(), caller.display());
    assertEquals("aTestWithoutADisplayNameIsShownByItsName", caller.shown());
  }

  /** What can't be seen in a display name is escaped, as in a drawn string. */
  @Test
  @DisplayName("sorting \u202e keeps \"it\"")
  void aDisplayNameIsQuotedAndEscaped() {
    assertEquals(
        "aDisplayNameIsQuotedAndEscaped (\"sorting \\u202e keeps \\\"it\\\"\")",
        Caller.find().shown());
  }

  /** TestNG: its {@code @Test}'s description, and none when it gives none. */
  @Test
  void aTestNgTestIsShownByItsDescription() {
    var described = alone(TestNgLikeSuite::described);
    assertEquals(Optional.of("sorting keeps every element"), described.display());
    assertEquals("described", described.name());
    assertEquals(Optional.empty(), alone(TestNgLikeSuite::undescribed).display());
    // only a test's own mark's description is its name, not another's
    assertEquals(Optional.empty(), alone(TestNgLikeSuite::noted).display());
  }

  /** A nested class's property is named from its outermost class; its id is as before. */
  @Nested
  class Inner {
    @Nested
    class Deeper {
      @Test
      void keepsSizeDeep() {
        var caller = Caller.find();
        assertEquals("CallerTest$Inner$Deeper#keepsSizeDeep", caller.property());
        assertEquals("io.proptastic.core.CallerTest$Inner$Deeper#keepsSizeDeep()", caller.id());
        assertEquals("keepsSizeDeep()", caller.signature());
      }
    }
  }

  /** Spock: the feature's own name, through the Groovy runtime, and an id of each feature's. */
  @Test
  void aSpockFeatureIsNamedAsItsSpecNamesIt() {
    var spec = new SpockLikeSpec();
    var size = alone(spec::feature0);
    var order = alone(spec::feature1);
    assertEquals(SpockLikeSpec.class, size.type());
    assertEquals("sort keeps the size", size.name());
    assertEquals(Optional.of("sort keeps the size"), size.selector());
    assertEquals("sort keeps the order", order.name());
    assertNotEquals(size.id(), order.id());
  }

  /** Kotest: its spec, by the lambda's file and line, and a rerun that runs the spec. */
  @Test
  void aKotlinTestLambdaIsNamedByItsSpecsLine() {
    var caller = alone(KotestLikeSpec::test);
    assertEquals(KotestLikeSpec.class, caller.type());
    assertTrue(caller.name().matches("KotestLikeSpec\\.java:\\d+"), caller.name());
    assertEquals(Optional.empty(), caller.selector());
  }

  /** A plain main: each property by its line, so two in one method aren't one id. */
  @Test
  void twoPropertiesInAPlainMainHaveIdsOfTheirOwn() {
    var callers = alone(PlainMain::main);
    var first = callers.get(0);
    var second = callers.get(1);
    assertEquals(PlainMain.class, first.type());
    assertTrue(first.name().matches("main \\(PlainMain\\.java:\\d+\\)"), first.name());
    assertNotEquals(first.id(), second.id());
    assertEquals(Optional.of("main"), first.selector());
  }
}
