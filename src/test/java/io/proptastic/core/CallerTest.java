package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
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
