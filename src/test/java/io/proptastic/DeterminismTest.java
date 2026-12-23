package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.core.TypedChoices.untyped;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.TypedChoices;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** {@code nondeterministic}: the same choices run again, warning when they don't agree (160). */
class DeterminismTest {
  private static final String HEADER =
      "proptastic: aProperty ran differently from the same choices (seed 0x5eed)\n";

  private static final String HINTS =
      """
        ! look for the clock, hash codes, threads of its own, or state an earlier try left
        ! or say why it's fine: .allow("nondeterministic", "…")
      """;

  private static Runner.Attempt passing(TypedChoices drawn) {
    return new Runner.Attempt(drawn, null, null);
  }

  private static Runner.Attempt failing(TypedChoices drawn, String why) {
    return new Runner.Attempt(drawn, null, new AssertionError(why));
  }

  private static Determinism.Again again(
      Function<TypedChoices, Runner.Attempt> attempt, boolean allowed, boolean ranOut) {
    return new Determinism.Again(
        "aProperty",
        allowed,
        attempt,
        (one, other) -> String.valueOf(one.getMessage()).equals(other.getMessage()),
        ranOut,
        0x5eedL,
        Optional.empty());
  }

  private static String stderr(Runnable run) {
    var err = new ByteArrayOutputStream();
    var was = System.err;
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    try {
      run.run();
    } finally {
      System.setErr(was);
    }
    return err.toString(StandardCharsets.UTF_8);
  }

  /**
   * A failure that fails as the same bug each time it runs again, as shrinking's candidates do
   * here, says nothing ran differently: its runs are compared as bugs, not as their values.
   */
  @Test
  void aFailureThatShrinksAlikeEachTimeWarnsOfNothing() {
    var said =
        stderr(() ->
            assertThrows(
                PropertyFailure.class,
                () ->
                    forAll(lists(integers()))
                        .seed(0x5eedL)
                        .check(xs -> assertTrue(xs.size() < 5, "too long: " + xs))));
    assertEquals("", said);
  }

  @Test
  void theTriesRunAgainAreSpreadEvenly() {
    assertEquals(List.of(), Determinism.spread(0));
    assertEquals(List.of(0, 1, 2), Determinism.spread(3));
    assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), Determinism.spread(10));
    assertEquals(List.of(1, 4, 7, 10, 13, 16, 19, 22, 25, 28), Determinism.spread(30));
    assertEquals(List.of(0, 1, 2, 3, 4, 6, 7, 8, 9, 10), Determinism.spread(11));
  }

  @Test
  void twoRunsDifferWhenOnePassesOrTheyFailOtherwise() {
    var one = new AssertionError("one");
    var other = new AssertionError("other");
    var same =
        new java.util.function.BiPredicate<Throwable, Throwable>() {
          @Override
          public boolean test(Throwable first, Throwable second) {
            return first.getMessage().equals(second.getMessage());
          }
        };
    assertEquals(Optional.empty(), Determinism.differs(null, null, same));
    assertEquals(Optional.of("passed, then failed"), Determinism.differs(null, one, same));
    assertEquals(Optional.of("failed, then passed"), Determinism.differs(one, null, same));
    assertEquals(Optional.empty(), Determinism.differs(one, new AssertionError("one"), same));
    assertEquals(
        Optional.of("failed, then failed otherwise"), Determinism.differs(one, other, same));
  }

  @Test
  void aPassingTryThatFailsWhenRunAgainWarnsOnce() {
    var checks = new Determinism();
    for (int number = 1; number <= 30; number++) {
      checks.passed(number, untyped(number));
    }
    var ran = new ArrayList<Long>();
    var said =
        stderr(() ->
            checks.afterTries(
                again(
                    drawn -> {
                      ran.add(drawn.values()[0]);
                      return drawn.values()[0] >= 11 ? failing(drawn, "no") : passing(drawn);
                    },
                    false,
                    false)));
    // the tries kept are 1 to 30, so the 2nd, 5th, 8th and 11th go before one fails
    assertEquals(List.of(2L, 5L, 8L, 11L), ran);
    assertEquals(
        HEADER
            + "  ! nondeterministic: try 11 passed, then failed when run again from the same"
            + " choices\n"
            + HINTS,
        said);
    // once warned, nothing runs again
    ran.clear();
    assertEquals("", stderr(() -> checks.afterTries(again(drawn -> passing(drawn), false, false))));
  }

  @Test
  void theRerunLineIsAFactUnderTheHeader() {
    var said =
        Determinism.warning(
            "aProperty", 0x5eedL, "try 3 passed, then failed", Optional.of("PROPTASTIC_SEED=x"));
    assertThat(said)
        .startsWith(HEADER + "  rerun: PROPTASTIC_SEED=x\n  ! nondeterministic: try 3 passed");
  }

  @Test
  void manyTriesKeepOnesSpreadOverThemAll() {
    var checks = new Determinism();
    for (int number = 1; number <= 5_000; number++) {
      checks.passed(number, untyped(number));
    }
    var ran = new ArrayList<Long>();
    checks.afterTries(
        again(
            drawn -> {
              ran.add(drawn.values()[0]);
              return passing(drawn);
            },
            false,
            false));
    // kept every 4th, from the 1st: 1,250 of them, the 10 picked spread over all 5,000
    assertEquals(
        List.of(249L, 749L, 1_249L, 1_749L, 2_249L, 2_749L, 3_249L, 3_749L, 4_249L, 4_749L), ran);
  }

  @Test
  void everyTenthCandidateRunsAgainUpToTen() {
    var checks = new Determinism();
    var ran = new ArrayList<Long>();
    var deterministic =
        again(
            drawn -> {
              ran.add(drawn.values()[0]);
              return failing(drawn, "same");
            },
            false,
            false);
    for (int candidate = 1; candidate <= 500; candidate++) {
      checks.candidate(untyped(candidate), failing(untyped(candidate), "same"), deterministic);
    }
    assertEquals(List.of(10L, 20L, 30L, 40L, 50L, 60L, 70L, 80L, 90L, 100L), ran);
  }

  @Test
  void aCandidateThatPassesWhenRunAgainWarns() {
    var checks = new Determinism();
    var said =
        stderr(() -> {
          for (int candidate = 1; candidate <= 30; candidate++) {
            checks.candidate(
                untyped(candidate),
                failing(untyped(candidate), "x"),
                again(drawn -> passing(drawn), false, false));
          }
        });
    assertEquals(
        HEADER
            + "  ! nondeterministic: a candidate while shrinking failed, then passed when run again"
            + " from the same choices\n"
            + HINTS,
        said);
  }

  @Test
  void allowedOrOutOfBudgetNothingRunsAgain() {
    for (boolean[] how : new boolean[][] {{true, false}, {false, true}}) {
      var checks = new Determinism();
      checks.passed(1, untyped(1));
      var ran = new AtomicInteger();
      Function<TypedChoices, Runner.Attempt> counted =
          drawn -> {
            ran.incrementAndGet();
            return failing(drawn, "x");
          };
      for (int candidate = 1; candidate <= 10; candidate++) {
        checks.candidate(
            untyped(candidate), passing(untyped(candidate)), again(counted, how[0], how[1]));
      }
      checks.afterTries(again(counted, how[0], how[1]));
      assertEquals(0, ran.get());
    }
  }

  /** A check that fails once it has run 100 times: a try run again fails. */
  @Test
  void aPropertyThatCountsItsRunsWarnsAndStillPasses() {
    var calls = new AtomicInteger();
    var said =
        stderr(() ->
            forAll(integers())
                .seed(0x5eedL)
                .tries(100)
                .check(number -> assertThat(calls.incrementAndGet()).isLessThanOrEqualTo(100)));
    assertThat(said)
        .contains("ran differently from the same choices (seed 0x5eed)")
        .contains("  ! nondeterministic: try 6 passed, then failed when run again from the same")
        .contains(".allow(\"nondeterministic\", \"…\")");
  }

  @Test
  void aDeterministicPropertyRunsAtMostTenMoreChecksAndSaysNothing() {
    var checks = new AtomicInteger();
    var said =
        stderr(() ->
            forAll(integers()).seed(0x5eedL).tries(100).check(number -> checks.incrementAndGet()));
    assertEquals("", said);
    assertEquals(110, checks.get());
    checks.set(0);
    forAll(integers()).seed(0x5eedL).tries(4).check(number -> checks.incrementAndGet());
    assertEquals(8, checks.get());
  }

  @Test
  void allowedTheTriesArentRunAgain() {
    var calls = new AtomicInteger();
    var said =
        stderr(() ->
            forAll(integers())
                .seed(0x5eedL)
                .tries(100)
                .allow("nondeterministic", "it counts on purpose")
                .check(number -> assertThat(calls.incrementAndGet()).isLessThanOrEqualTo(100)));
    assertEquals("", said);
    assertEquals(100, calls.get());
  }

  @Test
  void aTryFarIntoManyIsNamedByItsNumber() {
    var checks = new Determinism();
    for (int number = 1; number <= 5_000; number++) {
      checks.passed(number, untyped(number));
    }
    // the picks are tries 249, 749, … 2,249, then 2,749, the first to fail
    var said =
        stderr(() ->
            checks.afterTries(
                again(
                    drawn -> drawn.values()[0] >= 2_500 ? failing(drawn, "no") : passing(drawn),
                    false,
                    false)));
    assertThat(said).contains("  ! nondeterministic: try 2,749 passed, then failed");
  }

  /**
   * A check that fails on a big number the first time it sees it, but not again: the first failure
   * stays failing, so shrinking goes on, and a candidate run again passes.
   */
  private static String shrunkWithACandidateThat(String then) {
    var calls = new java.util.HashMap<Integer, Integer>();
    var first = new java.util.concurrent.atomic.AtomicReference<Integer>();
    return stderr(() ->
        assertThrows(
            AssertionError.class,
            () ->
                forAll(integers().atLeast(0).atMost(1_000_000))
                    .seed(0x5eedL)
                    .check(number -> {
                      int seen = calls.merge(number, 1, Integer::sum);
                      if (number < 1_000) {
                        return;
                      }
                      first.compareAndSet(null, number);
                      if (seen > 1 && !number.equals(first.get())) {
                        if (then.equals("passes")) {
                          return;
                        }
                        throw new IllegalStateException("not the same failure");
                      }
                      throw new AssertionError("too big");
                    })));
  }

  @Test
  void aCandidateThatPassesWhenRunAgainWarnsWhileShrinking() {
    assertThat(shrunkWithACandidateThat("passes"))
        .contains(
            "  ! nondeterministic: a candidate while shrinking failed, then passed when run again"
                + " from the same choices");
  }

  @Test
  void aCandidateThatFailsOtherwiseWhenRunAgainWarnsToo() {
    assertThat(shrunkWithACandidateThat("fails otherwise"))
        .contains(
            "  ! nondeterministic: a candidate while shrinking failed, then failed otherwise when"
                + " run again from the same choices");
  }

  @Test
  void aFailureThatComesBackTheSameShrinksSayingNothing() {
    var said =
        stderr(() ->
            assertThrows(
                AssertionError.class,
                () ->
                    forAll(integers().atLeast(0).atMost(1_000_000))
                        .seed(0x5eedL)
                        .check(number -> assertThat(number).isLessThan(1_000))));
    assertEquals("", said);
  }
}
