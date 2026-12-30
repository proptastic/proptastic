package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Where proptastic colours what it prints, and that colour is only ever added. */
class ColourTest {
  private static final String FAILURE =
      """
      expected: <2> but was: <1>

      sortKeepsSize failed after 2 tries (seed 0x1ba2e4772f7cf8cc)
        shrunk counterexample: order = new Order(0, 1, 1)  // Order(held, quantity, limit)
                       pin it: .example(new Order(0L, 1L, 1L))
                        rerun: PROPTASTIC_SEED=0x1ba2e4772f7cf8cc ./gradlew test --tests 'T.t'\
      """;

  private static final String STATEFUL =
      """
      does not follow spec Reserve sha256:a125e337 (TLA+)
      step 2 is not one spec Reserve allows: reserve("B")
        allowed position = 80, reserved = 15, status = {B=rejected}
        did     position = 80, reserved = 30, status = {B=approved}
        differs reserved 15 → 30 · status[B] rejected → approved
        breaks  invariant Within: position <= Limit, with position = 110, Limit = 100
        keeps   invariant Accounted

      aCheckThenExecuteDeskDoesnt failed after 2 tries (seed 0x5eed)
        shrunk steps:
          1. reserve("A")
          2. reserve("B")    ← position 80, reserved 30
        pin it:
          .example(step("reserve", "A"), step("reserve", "B"))
        rerun:
          PROPTASTIC_SEED=0x5eed ./gradlew test --tests 'T.t'\
      """;

  private static final String PASS =
      """
      followed model Trading.reserve 0.1.0 on 100 tries (Lean; proved x) · outcomes fits 42
        how sure: 0 of 100 tries failed, so under 3% of inputs drawn this way fail it (95% confidence)
          the bound: if 2.95% of inputs drawn this way failed, all 100 tries would pass
            only 5% of the time
             why: https://example.org/how-sure
      ! most steps left the model: widen the constants TLC checked\
      """;

  private static final String INVARIANT =
      """
      invariant "no balance goes below zero" broke after step 3: withdraw("alice", 1)

      t failed after 1 try (seed 0x1)
        shrunk counterexample:
          xs = [0, 0]
          // Order(held, quantity, limit)\
      """;

  private static final String THREADS =
      """
      deadlock: thread 1 holds "NewYork", waits for "London"; thread 2 holds "London", waits for x

      t failed after 5 tries (seed 0x5eed)
        shrunk steps:
          thread 1                          thread 2
          1. move("NewYork", "London", 1)
               locks "NewYork"
                                            1. move("London", "NewYork", 1)
                                                 waits for "NewYork"
               unlocks "NewYork"
               locks and unlocks "NewYork"
               locks and unlocks
               → true
        pin it:
          .example(thread(BooksStep.move("NewYork", "London", 1L)), thread())\
      """;

  private static final String NO_ORDER =
      """
      no order of the threads' steps, one at a time, gives what they saw
        they saw:       thread 1: withdraw(2) → true
                        thread 2: withdraw(24) → true
        one at a time:  withdraw(24) → true, then withdraw(2) → false
        the threads left:  balance 74
      invariant "no overdraft" broke after the threads' steps
      step 1 of thread 2 failed: withdraw(60)\
      """;

  private static Map<String, String> env(String... pairs) {
    var env = new java.util.HashMap<String, String>();
    for (int i = 0; i < pairs.length; i += 2) {
      env.put(pairs[i], pairs[i + 1]);
    }
    return env;
  }

  @Test
  void colourIsOnlyEverAdded() {
    for (var text :
        List.of(FAILURE, STATEFUL, PASS, INVARIANT, THREADS, NO_ORDER, "a line of no shape")) {
      var painted = Colour.paint(text);
      assertEquals(text, Colour.stripped(painted), "stripped of its colour, it's the plain text");
    }
    for (var text : List.of(FAILURE, STATEFUL, PASS, INVARIANT, THREADS, NO_ORDER)) {
      assertNotEquals(text, Colour.paint(text), "each of these shapes has colour");
    }
    assertEquals("expected: <2> but was: <1>", Colour.paint("expected: <2> but was: <1>"));
  }

  @Test
  void aReplayTokensFailureHasItsHeaderAndItsLinePainted() {
    var painted =
        Colour.paint(
            """
            sorts failed on the replayed input
                      replay: PROPTASTIC_REPLAY=pt1_50f2b393_1
            """);
    assertTrue(
        painted.startsWith("\u001b[1msorts\u001b[0m \u001b[1;31mfailed\u001b[0m on the"), painted);
    assertTrue(
        painted.contains(
            "\u001b[2mreplay:\u001b[0m \u001b[36mPROPTASTIC_REPLAY=pt1_50f2b393_1\u001b[0m\n"),
        painted);
  }

  @Test
  void theRolesAreMutastics() {
    var failure = Colour.paint(FAILURE);
    assertTrue(failure.contains("\u001b[1;31mfailed\u001b[0m"), "red only on the word: " + failure);
    assertTrue(failure.contains("\u001b[36m0x1ba2e4772f7cf8cc\u001b[0m"), "the seed to copy");
    assertTrue(failure.contains("\u001b[2mpin it:\u001b[0m"), "a label, dim");
    assertTrue(failure.contains("\u001b[36m.example(new Order(0L, 1L, 1L))\u001b[0m"));
    assertTrue(failure.contains("\u001b[2m  // Order(held, quantity, limit)\u001b[0m"));
    var pass = Colour.paint(PASS);
    assertTrue(pass.startsWith("\u001b[32mfollowed\u001b[0m model \u001b[1mTrading.reserve"));
    assertTrue(pass.contains("\u001b[36m0.1.0\u001b[0m"), pass);
    assertTrue(pass.contains("\u001b[33m! most steps"), pass);
    assertTrue(pass.contains("    \u001b[2mthe bound:\u001b[0m if 2.95%"), "the long form's label");
    assertTrue(pass.contains("\n      only 5% of the time\n"), "its text, plain");
    assertTrue(
        pass.contains("\u001b[2mwhy:\u001b[0m \u001b[36mhttps://example.org/how-sure\u001b[0m"),
        "where it's explained, to follow");
    var stateful = Colour.paint(STATEFUL);
    assertTrue(stateful.startsWith("\u001b[1;31mdoes not follow\u001b[0m spec"), stateful);
    assertTrue(
        stateful.contains("\u001b[2m2.\u001b[0m \u001b[1mreserve(\"B\")\u001b[0m"), stateful);
    assertTrue(
        stateful.contains(
            "  \u001b[2mdiffers\u001b[0m \u001b[33mreserved\u001b[0m 15 → 30 ·"
                + " \u001b[33mstatus[B]\u001b[0m rejected → approved\n"),
        "the variables that differ, amber: " + stateful);
    assertTrue(
        stateful.contains(
            "  \u001b[1;31mbreaks\u001b[0m  \u001b[2minvariant\u001b[0m \u001b[1mWithin\u001b[0m:"),
        stateful);
    assertTrue(
        stateful.contains(
            "  \u001b[32mkeeps\u001b[0m   \u001b[2minvariant\u001b[0m \u001b[1mAccounted\u001b[0m"),
        stateful);
    var unchecked = Colour.paint("  invariants Within not checked: set PROPTASTIC_TLC to …");
    assertTrue(unchecked.contains("\u001b[33mnot checked\u001b[0m"), unchecked);
  }

  @Test
  void threadsShowTheirColumnsAndLocks() {
    var threads = Colour.paint(THREADS);
    assertTrue(threads.startsWith("\u001b[1;31mdeadlock\u001b[0m: thread 1"), threads);
    assertTrue(
        threads.contains(
            "    \u001b[1mthread 1\u001b[0m                          \u001b[1mthread 2\u001b[0m\n"),
        threads);
    assertTrue(threads.contains("\u001b[2mlocks\u001b[0m \u001b[1m\"NewYork\"\u001b[0m"), threads);
    assertTrue(threads.contains("\u001b[2mwaits for\u001b[0m \u001b[1m\"NewYork\"\u001b[0m"));
    assertTrue(threads.contains("\u001b[2munlocks\u001b[0m \u001b[1m\"NewYork\"\u001b[0m"));
    assertTrue(
        threads.contains("\u001b[2mlocks and unlocks\u001b[0m \u001b[1m\"NewYork\"\u001b[0m\n"),
        threads);
    assertTrue(threads.contains("\u001b[2mlocks and unlocks\u001b[0m\n"), threads);
    assertTrue(threads.contains("\u001b[36m.example(thread(BooksStep.move(\"NewYork\""), threads);
    var passed =
        Colour.paint(
            "passed on 2 threads, 100 runs (every schedule with up to 2 preemptions: 4,812)"
                + " · no deadlock · each fits an order of its steps, one at a time");
    assertTrue(
        passed.startsWith(
            "\u001b[32mpassed\u001b[0m on \u001b[1m2 threads\u001b[0m, 100 runs"
                + " (\u001b[1mevery schedule with up to 2 preemptions: 4,812\u001b[0m) · no"),
        passed);
    var noOrder = Colour.paint(NO_ORDER);
    assertTrue(noOrder.startsWith("\u001b[1;31mno order\u001b[0m of the threads'"), noOrder);
    assertTrue(noOrder.contains("  \u001b[2mthey saw:\u001b[0m       thread 1:"), noOrder);
    assertTrue(noOrder.contains("  \u001b[2mone at a time:\u001b[0m  withdraw(24)"), noOrder);
    assertTrue(noOrder.contains("  \u001b[2mthe threads left:\u001b[0m  balance"), noOrder);
    assertTrue(noOrder.contains("\u001b[1;31mbroke\u001b[0m after the threads'"), noOrder);
    assertTrue(noOrder.contains("of thread 2 \u001b[1;31mfailed\u001b[0m: withdraw"), noOrder);
  }

  @Test
  void autoColoursWhereColourIsRenderedAndNowhereElse() {
    assertFalse(Colour.on(env(), false, false), "a build tool's pipe: plain");
    assertTrue(Colour.on(env(), true, false), "the test's own terminal");
    assertTrue(Colour.on(env(), false, true), "IntelliJ's test runner");
    assertFalse(Colour.on(env("GITHUB_ACTIONS", "true"), false, false), "its reports are files");
    assertTrue(Colour.on(env("FORCE_COLOR", "1"), false, false));
    assertFalse(Colour.on(env("FORCE_COLOR", "0"), true, false));
    assertFalse(Colour.on(env("NO_COLOR", "1"), true, true));
    assertFalse(Colour.on(env("TERM", "dumb"), true, false));
    assertFalse(Colour.on(env("NO_COLOR", "1", "FORCE_COLOR", "1"), true, false));
    assertFalse(Colour.on(env("PROPTASTIC_AGENT", "1"), true, false), "an agent reads it plain");
    assertFalse(Colour.on(env("PROPTASTIC_MUTANT", "m1"), true, false), "so does mutastic");
  }

  @Test
  void theSettingWins() {
    assertTrue(Colour.on(env("PROPTASTIC_COLOR", "always", "NO_COLOR", "1"), false, false));
    assertFalse(Colour.on(env("PROPTASTIC_COLOR", "never", "FORCE_COLOR", "1"), true, true));
    assertTrue(Colour.on(env("PROPTASTIC_COLOR", "AUTO"), true, false));
    var refused =
        assertThrows(
            IllegalArgumentException.class,
            () -> Colour.on(env("PROPTASTIC_COLOR", "yes"), true, false));
    assertEquals("PROPTASTIC_COLOR is yes: it takes auto, always or never", refused.getMessage());
  }
}
