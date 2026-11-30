package io.proptastic.core;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A failure's stack as its test reads: the check's body as the test method, at its own line. */
class TestFramesTest {
  private static StackTraceElement frame(String type, String method, int line) {
    return new StackTraceElement(type, method, type + ".java", line);
  }

  private static final StackTraceElement ASSERTION =
      frame("org.junit.jupiter.api.AssertEquals", "failNotEqual", 197);
  private static final StackTraceElement RUNNER = frame("io.proptastic.Runner", "run", 120);
  private static final StackTraceElement CHECK = frame("io.proptastic.Property1", "check", 60);
  private static final StackTraceElement JUNIT = frame("org.junit.Engine", "execute", 10);

  /**
   * A real property's failure: the first frame in this class is this test, at the assertion's line,
   * and none of proptastic's frames come before it.
   */
  @Test
  void aFailingPropertyReadsAsItsTestAtTheAssertion() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers())
                    .check(
                        number -> {
                          assertTrue(number > 1_000, "small");
                        }));
    var frames = failure.getStackTrace();
    int mine = 0;
    while (!frames[mine].getClassName().equals(TestFramesTest.class.getName())) {
      mine++;
    }
    assertEquals("aFailingPropertyReadsAsItsTestAtTheAssertion", frames[mine].getMethodName());
    var assertion = failure.getCause().getStackTrace();
    var assertedAt =
        Arrays.stream(assertion)
            .filter(frame -> frame.getClassName().equals(TestFramesTest.class.getName()))
            .findFirst()
            .orElseThrow()
            .getLineNumber();
    assertEquals(assertedAt, frames[mine].getLineNumber());
    for (int above = 0; above < mine; above++) {
      assertTrue(
          !frames[above].getClassName().startsWith("io.proptastic."), frames[above].toString());
    }
  }

  /** A one-line body: Surefire's summary is {@code SortTest.sortKeepsSize:18}. */
  @Test
  void aSerializableLambdaReadsAsItsTestAtItsLine() {
    var frames =
        new StackTraceElement[] {
          ASSERTION,
          frame("SortTest", "lambda$sortKeepsSize$e36ab020$1", 18),
          CHECK,
          RUNNER,
          frame("SortTest", "sortKeepsSize", 18),
          JUNIT
        };
    assertArrayEquals(
        new StackTraceElement[] {ASSERTION, frame("SortTest", "sortKeepsSize", 18), JUNIT},
        TestFrames.asTheTest(frames));
  }

  /** A body over several lines keeps the assertion's line, not the call's. */
  @Test
  void aBodyOverSeveralLinesKeepsTheAssertionsLine() {
    var frames =
        new StackTraceElement[] {
          ASSERTION,
          frame("SortTest", "lambda$sortKeepsSize$0", 21),
          CHECK,
          frame("SortTest", "sortKeepsSize", 18),
          JUNIT
        };
    assertEquals(frame("SortTest", "sortKeepsSize", 21), TestFrames.asTheTest(frames)[1]);
    assertEquals(3, TestFrames.asTheTest(frames).length);
  }

  @Test
  void aKotlinLambdaReadsAsItsTestToo() {
    var frames =
        new StackTraceElement[] {
          ASSERTION,
          frame("SortTest", "sortKeepsSize$lambda$0", 9),
          CHECK,
          frame("SortTest", "sortKeepsSize", 8),
          JUNIT
        };
    assertArrayEquals(
        new StackTraceElement[] {ASSERTION, frame("SortTest", "sortKeepsSize", 9), JUNIT},
        TestFrames.asTheTest(frames));
  }

  /** Spock's: a Groovy closure's {@code doCall}, in a class named for its feature method. */
  @Test
  void aGroovyClosureReadsAsItsFeatureMethod() {
    var frames =
        new StackTraceElement[] {
          frame("org.spockframework.runtime.SpockRuntime", "verifyCondition", 44),
          frame("SortSpec$__spock_feature_0_0_closure1", "doCall", 11),
          frame("groovy.lang.Closure", "call", 433),
          CHECK,
          RUNNER,
          frame("org.codehaus.groovy.vmplugin.v8.IndyInterface", "fromCache", 321),
          frame("SortSpec", "$spock_feature_0_0", 11),
          JUNIT
        };
    var asTheTest = TestFrames.asTheTest(frames);
    assertEquals(3, asTheTest.length);
    assertEquals("SortSpec", asTheTest[1].getClassName());
    assertEquals("$spock_feature_0_0", asTheTest[1].getMethodName());
    assertEquals(11, asTheTest[1].getLineNumber());
  }

  /** No lambda, or none with its method below it: the stack is as it was. */
  @Test
  void aStackWithoutALambdaInItsTestIsLeftAlone() {
    var plain = new StackTraceElement[] {ASSERTION, frame("SortTest", "sortKeepsSize", 18), JUNIT};
    assertArrayEquals(plain, TestFrames.asTheTest(plain));
    var elsewhere =
        new StackTraceElement[] {ASSERTION, frame("SortTest", "lambda$other$0", 30), CHECK, JUNIT};
    assertArrayEquals(elsewhere, TestFrames.asTheTest(elsewhere));
  }

  @Test
  void eachCompilersLambdaNamesItsMethod() {
    assertEquals(Optional.of("sortKeepsSize"), TestFrames.enclosing("lambda$sortKeepsSize$0"));
    assertEquals(
        Optional.of("sortKeepsSize"), TestFrames.enclosing("lambda$sortKeepsSize$e36ab020$1"));
    assertEquals(Optional.of("sortKeepsSize"), TestFrames.enclosing("sortKeepsSize$lambda$0"));
    assertEquals(Optional.empty(), TestFrames.enclosing("sortKeepsSize"));
    assertEquals(Optional.empty(), TestFrames.enclosing("lambda$"));
  }
}
