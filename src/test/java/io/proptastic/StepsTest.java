package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Bug;
import io.proptastic.core.InvariantBroken;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.Step;
import io.proptastic.core.Trace;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A stateful test: its steps drawn and taken, what a failure says, and how it shrinks. */
class StepsTest {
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

  /** A count, with no {@code toString} of its own. */
  static final class Counter {
    int value;
  }

  private static Steps<Counter> counting() {
    return steps(Counter::new)
        .step("add", integers().atLeast(0).atMost(10), (counter, amount) -> counter.value += amount)
        .invariant("stays below 15", counter -> counter.value < 15);
  }

  @Test
  void anInvariantThatBreaksShrinksToTheFewestStepsAndPinsThem() {
    var failure = assertThrows(PropertyFailure.class, () -> forAll(counting()).seed(1).check());
    var message = failure.getMessage();
    assertTrue(
        message.startsWith("invariant \"stays below 15\" broke after step 2: add("), message);
    assertTrue(message.contains("  shrunk steps:\n    1. add("), message);
    assertFalse(message.contains("    3. "), message);
    // a state with no toString of its own says nothing after the last step
    assertFalse(message.contains("←"), message);
    assertTrue(message.contains("step(\"add\", "), message);
    // a pin by name says where a pin the compiler checks comes from, dim, on a line of its own
    assertTrue(message.contains(")\n    // typed pins come from @StepBuilder"), message);
  }

  /**
   * Whatever the seed: seed 1 once stopped at {@code add(2), add(3), add(10)}, as the step's kind,
   * a choice of one, sat between its flag and its amount and kept the amounts from being gathered.
   */
  @Test
  void aBrokenInvariantShrinksToTwoStepsWhateverTheSeed() {
    for (long each = 1; each <= 30; each++) {
      long seed = each;
      var message =
          assertThrows(PropertyFailure.class, () -> forAll(counting()).seed(seed).check())
              .getMessage();
      assertTrue(message.startsWith("invariant \"stays below 15\" broke after step 2"), message);
    }
  }

  /** A step of a count, as a record. */
  record Add(int amount) {}

  @Test
  void recordStepsPinAsTheirRecordsWithNoNote() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        steps(
                                Counter::new,
                                domain(integers().atLeast(0).atMost(10), Add::new),
                                (counter, add) -> counter.value += add.amount())
                            .invariant("stays below 15", counter -> counter.value < 15))
                    .seed(1)
                    .check());
    var message = failure.getMessage();
    assertTrue(message.contains("new Add("), message);
    assertFalse(message.contains("typed pins come from"), message);
  }

  @Test
  void aPinnedRunIsTakenAsWritten() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () -> forAll(counting()).example(step("add", 10), step("add", 5)).tries(0).check());
    var message = failure.getMessage();
    assertTrue(message.startsWith("invariant \"stays below 15\" broke after step 2: add(5)"));
    assertTrue(message.contains("failed on example 1 of 1"), message);
    assertTrue(message.contains("  steps:\n    1. add(10)\n    2. add(5)"), message);
  }

  @Test
  void aStepWhosePreconditionDoesNotHoldIsSkipped() {
    forAll(
            steps(Counter::new)
                .step(
                    "add",
                    integers().atLeast(0).atMost(10),
                    (counter, amount) -> counter.value += amount)
                .when(counter -> counter.value < 5)
                .invariant("stays below 15", counter -> counter.value < 15))
        .tries(200)
        .check();
  }

  @Test
  void aStepThatAssumesSkipsItselfNotTheTry() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        steps(Counter::new)
                            .step(
                                "never",
                                integers(),
                                (counter, amount) -> {
                                  assume(false);
                                  counter.value = 100;
                                })
                            .step("bump", (Steps.Step0<Counter>) counter -> counter.value++)
                            .invariant("stays below 3", counter -> counter.value < 3))
                    .seed(1)
                    .check());
    var message = failure.getMessage();
    assertTrue(message.contains("    3. bump()"), message);
    assertFalse(message.contains("never("), message);
  }

  @Test
  void aStepsOwnFailureLeadsAndNamesTheStep() {
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        steps(Counter::new)
                            .step(
                                "add",
                                integers().atLeast(0).atMost(10),
                                (counter, amount) -> {
                                  counter.value += amount;
                                  assertTrue(counter.value < 15, "too much");
                                }))
                    .seed(1)
                    .check());
    // the step's assertion is the test's own line, so it leads
    assertTrue(
        failed
            .getMessage()
            .matches(
                "(?s)↳ assertTrue\\(counter.value < 15, \"too much\"\\)   StepsTest.java:\\d+\n"
                    + "too much ==> .*\nstep \\d failed: add\\(\\d+\\)\n\n.*"),
        failed.getMessage());

    var threw =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        steps(Counter::new)
                            .step(
                                "boom",
                                (Steps.Step0<Counter>)
                                    counter -> {
                                      throw new IllegalStateException("boom");
                                    }))
                    .check());
    assertTrue(
        threw
            .getMessage()
            .matches(
                "(?s)↳ throw new IllegalStateException\\(\"boom\"\\)   StepsTest.java:\\d+\n"
                    + "IllegalStateException: boom\nstep 1 threw: boom\\(\\)\n.*"),
        threw.getMessage());
    assertTrue(threw.getCause() instanceof IllegalStateException);
  }

  @Test
  void anInvariantIsCheckedAtTheStart() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        steps(Counter::new)
                            .step("add", (Steps.Step0<Counter>) counter -> counter.value++)
                            .invariant("starts above zero", counter -> counter.value > 0))
                    .check());
    assertTrue(
        failure.getMessage().startsWith("invariant \"starts above zero\" broke at the start"));
    assertTrue(failure.getMessage().contains("(none: it failed at the start)"));
  }

  @Test
  void twoInvariantsAreTwoBugs() {
    var trace = new Trace(List.of(new Step("add", List.of(1))), Optional.empty(), false);
    var conserved = Bug.of(new InvariantBroken("money is conserved", trace), StepsTest.class);
    var negative = Bug.of(new InvariantBroken("no balance goes below zero", trace), getClass());
    assertFalse(conserved.same(negative));
    assertTrue(
        conserved.same(Bug.of(new InvariantBroken("money is conserved", trace), getClass())));
  }

  @Test
  void aPinThatNamesNoStepSaysSo() {
    var property = forAll(counting());
    var unknown = assertThrows(IllegalArgumentException.class, () -> property.example(step("x")));
    assertEquals("there's no step called \"x\"", unknown.getMessage());
    var arity =
        assertThrows(IllegalArgumentException.class, () -> property.example(step("add", 1, 2)));
    assertEquals("step \"add\" takes 1 arguments, and the example gives 2", arity.getMessage());
    var notAStep = assertThrows(IllegalArgumentException.class, () -> property.example(1));
    assertTrue(notAStep.getMessage().startsWith("an example of these steps is step(name"));
  }

  @Test
  void stepsAreNamedOnceAndHaveOne() {
    var twice =
        assertThrows(
            IllegalArgumentException.class,
            () ->
                steps(Counter::new)
                    .step("add", (Steps.Step0<Counter>) counter -> {})
                    .step("add", (Steps.Step0<Counter>) counter -> {}));
    assertTrue(twice.getMessage().startsWith("there's a step called \"add\" already"));
    assertThrows(IllegalStateException.class, () -> forAll(steps(Counter::new)));
    assertThrows(IllegalStateException.class, () -> steps(Counter::new).when(counter -> true));
    assertThrows(
        IllegalStateException.class,
        () ->
            steps(Counter::new, integers(), (counter, amount) -> counter.value += amount)
                .when(counter -> true));
  }
}
