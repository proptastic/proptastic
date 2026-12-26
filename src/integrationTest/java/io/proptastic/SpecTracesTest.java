package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import io.proptastic.core.Step;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A stateful test that follows a TLA+ spec with no graph beside it: every step of every run goes to
 * TLC once the runs are done, each distinct step once, at the constants the spec's config sets.
 */
class SpecTracesTest {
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

  /** A count the steps raise. */
  static final class Counter {
    long value;
  }

  private static final String COUNTER =
      """
      ---- MODULE Counter ----
      EXTENDS Naturals
      CONSTANT Most
      VARIABLE x
      Init == x = 0
      Inc == x < Most /\\ x' = x + 1
      Reset == x' = 0
      Next == Inc \\/ Reset
      Small == x <= Most
      ====
      """;

  /** The counter's spec and config, counting to a million, with no graph beside them. */
  private Path counter(String config) throws IOException {
    var tla = Files.createDirectories(dir.resolve("models/tla"));
    Files.writeString(tla.resolve("Counter.tla"), COUNTER);
    Files.writeString(tla.resolve("Counter.cfg"), config);
    return tla.resolve("Counter.dot");
  }

  private Spec<Counter> counter() throws IOException {
    var graph = counter("CONSTANT Most = 1000000\nINIT Init\nNEXT Next\nINVARIANT Small\n");
    return spec("Counter", graph, counter -> Map.of("x", counter.value), counter -> true);
  }

  private static Steps<Counter> counting(Steps.Step0<Counter> inc) {
    return steps(Counter::new).step("inc", inc).step("reset", counter -> counter.value = 0);
  }

  private static String printed(Runnable property) {
    var was = System.out;
    var bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      property.run();
    } finally {
      System.setOut(was);
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }

  /** A counter that only resets once it's past 2, where the model it's held to ends. */
  private static final String PAST_TWO =
      """
      ---- MODULE PastTwo ----
      EXTENDS Naturals
      VARIABLE x
      Init == x = 0
      Inc == x' = x + 1
      Reset == x > 2 /\\ x' = 0
      Next == Inc \\/ Reset
      ====
      """;

  private Spec<Counter> pastTwo(Function<Counter, Map<String, ?>> projection) throws IOException {
    var tla = Files.createDirectories(dir.resolve("models/tla"));
    Files.writeString(tla.resolve("PastTwo.tla"), PAST_TWO);
    Files.writeString(tla.resolve("PastTwo.cfg"), "INIT Init\nNEXT Next\n");
    return spec("PastTwo", tla.resolve("PastTwo.dot"), projection, counter -> counter.value <= 2);
  }

  /**
   * Once a run leaves the model, the rest of it isn't checked, even where it comes back: its reset,
   * from past 2, would be judged from the last state the model saw, 2, where no reset is.
   */
  @Test
  void aRunThatLeftTheModelIsntCheckedWhenItComesBack() throws IOException {
    var spec = pastTwo(counter -> Map.of("x", counter.value));
    var said =
        printed(() ->
            forAll(
                    steps(Counter::new)
                        .step("inc", counter -> counter.value++)
                        .step("reset", counter -> counter.value = 0)
                        .when(counter -> counter.value > 2))
                .unreachable("Reset", "a reset comes only past 2, outside the model")
                .seed(1)
                .follows(spec));
    assertTrue(said.startsWith("followed spec PastTwo sha256:"), said);
  }

  /** A state that gives a variable the spec doesn't declare is refused, naming it. */
  @Test
  void aStateGivingAVariableTheSpecDoesntDeclareIsRefused() throws IOException {
    var spec = pastTwo(counter -> Map.of("x", counter.value, "y", 0L));
    var refused =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(steps(Counter::new).step("inc", counter -> counter.value++))
                    .seed(1)
                    .follows(spec));
    assertTrue(refused.getMessage().contains("y isn't one of its variables"), refused.getMessage());
  }

  @Test
  void withoutAGraphEachDistinctStepGoesToTlcOnce() throws IOException {
    var spec = counter();
    var said = printed(() -> forAll(counting(counter -> counter.value++)).seed(1).follows(spec));
    var line =
        Pattern.compile(
                "followed spec Counter sha256:[0-9a-f]{8} on 1,000 runs \\(TLC traces:"
                    + " (?<steps>[\\d,]+) steps, (?<distinct>[\\d,]+) distinct\\) · actions Inc"
                    + " [\\d,]+ · Reset [\\d,]+ · left the model 0%\n  how sure: 0 of 1,000 runs"
                    + " failed, so under 0.3% of runs drawn this way fail it \\(95% confidence\\)\n")
            .matcher(said);
    assertTrue(line.lookingAt(), said);
    long steps = Long.parseLong(line.group("steps").replace(",", ""));
    long distinct = Long.parseLong(line.group("distinct").replace(",", ""));
    assertTrue(distinct < steps, said);
  }

  @Test
  void aStepThatSilentlyDoesNothingFailsAsTheGraphWouldSay() throws IOException {
    var spec = counter();
    var failure =
        assertThrows(
            PropertyFailure.class, () -> forAll(counting(counter -> {})).seed(1).follows(spec));
    assertTrue(
        failure
            .getMessage()
            .matches(
                "(?s)does not follow spec Counter sha256:[0-9a-f]{8} \\(TLA\\+\\)\nstep 1 is not"
                    + " one spec Counter allows: inc\\(\\)\n  allowed x = 1\n  did     x = 0\n"
                    + "  differs x 1 → 0\n  keeps   invariant Small\n.*"),
        failure.getMessage());
  }

  @Test
  void aStepFarIntoARunShrinksToTheShortestRunThatTakesIt() throws IOException {
    var spec = counter();
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        counting(
                            counter -> counter.value = counter.value == 3 ? 0 : counter.value + 1))
                    .seed(1)
                    .follows(spec));
    assertTrue(
        failure
            .getMessage()
            .contains(
                "\nstep 4 is not one spec Counter allows: inc()\n  allowed x = 4\n  did     x = 0\n"),
        failure.getMessage());
    assertTrue(
        failure
            .getMessage()
            .contains(
                "  shrunk steps:\n    1. inc()\n    2. inc()\n    3. inc()\n"
                    + "    4. inc()\n  pin it:"),
        failure.getMessage());
  }

  @Test
  void aStepTheSpecDoesntAllowFailsBeforeAnInvariantTheSameStepBreaks() throws IOException {
    var spec = counter();
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        counting(counter ->
                                counter.value = counter.value == 3 ? 10 : counter.value + 1)
                            .invariant("under ten", counter -> counter.value < 10))
                    .seed(1)
                    .follows(spec));
    assertTrue(
        failure
            .getMessage()
            .contains(
                "\nstep 4 is not one spec Counter allows: inc()\n  allowed x = 4\n  did     x = 10\n"),
        failure.getMessage());
  }

  /**
   * A run another check cut short leaves steps TLC never judged: the next run isn't failed by them.
   */
  @Test
  void aRunCutShortLeavesNothingForTheNextToFailBy() throws IOException {
    var spec = counter().following(Map.of());
    var judge = spec.later();
    assertNotNull(judge);
    var counter = new Counter();
    spec.start(counter);
    counter.value = 5;
    spec.step(counter, List.of(new Step("inc", List.of())));
    assertTrue(judge.failed(), "0 to 5 isn't one the spec allows");

    var cutShort = new Counter();
    spec.start(cutShort);
    cutShort.value = 7;
    spec.step(cutShort, List.of(new Step("inc", List.of())));

    spec.start(new Counter());
    assertDoesNotThrow(spec::end);
  }

  @Test
  void aStateTheSpecDoesntStartFromFails() throws IOException {
    var spec = counter();
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        steps(
                                () -> {
                                  var counter = new Counter();
                                  counter.value = 1;
                                  return counter;
                                })
                            .step("inc", counter -> counter.value++)
                            .step("reset", counter -> counter.value = 0))
                    .seed(1)
                    .follows(spec));
    assertTrue(
        failure
            .getMessage()
            .contains(
                "the state steps start from, {\"x\"=1}, isn't one of spec Counter's initial states"),
        failure.getMessage());
  }

  @Test
  void aSpecVariableTheStateDoesntGiveIsRefused() throws IOException {
    var graph = counter("CONSTANT Most = 1000000\nINIT Init\nNEXT Next\n");
    var spec = spec("Counter", graph, (Counter counter) -> Map.of("y", counter.value), any -> true);
    var failure =
        assertThrows(
            PropertyFailure.class,
            () -> forAll(counting(counter -> counter.value++)).seed(1).follows(spec));
    assertTrue(
        failure
            .getMessage()
            .contains(
                "spec Counter has no graph, so TLC judges each step from the whole state, and the"
                    + " state doesn't give its variable x"),
        failure.getMessage());
  }

  @Test
  void valuesPastTlcs32BitIntegersLeaveTheModel() throws IOException {
    var spec = counter();
    var said =
        printed(() ->
            forAll(
                    steps(Counter::new)
                        .step("inc", counter -> counter.value++)
                        .step("reset", counter -> counter.value = 0)
                        .step("jump", counter -> counter.value = 1L << 31))
                .seed(1)
                .follows(spec));
    assertTrue(said.contains("(TLC traces: "), said);
    assertTrue(!said.contains("left the model 0%"), said);
    // each run's own steps only: none run again for nondeterministic is counted
    var alone =
        printed(() ->
            forAll(
                    steps(Counter::new)
                        .step("inc", counter -> counter.value++)
                        .step("reset", counter -> counter.value = 0)
                        .step("jump", counter -> counter.value = 1L << 31))
                .seed(1)
                .allow(Determinism.CHECK, "runs nothing again")
                .follows(spec));
    assertEquals(alone.lines().findFirst(), said.lines().findFirst());
  }

  @Test
  void withoutTlcTheStepsArentCheckedAndThePassSaysSo() throws IOException {
    var spec = counter();
    var tlc = System.getProperty(Setting.TLC.property());
    System.clearProperty(Setting.TLC.property());
    try {
      var said = printed(() -> forAll(counting(counter -> {})).seed(1).follows(spec));
      assertTrue(said.contains("(TLC traces: "), said);
      assertTrue(
          said.contains("\n! the steps weren't checked: set PROPTASTIC_TLC to TLC's tla2tools.jar"),
          said);
    } finally {
      System.setProperty(Setting.TLC.property(), tlc);
    }
  }

  @Test
  void anActionThatNeverComesUpStillFails() throws IOException {
    var spec = counter();
    var floor =
        assertThrows(
            AssertionError.class,
            () ->
                forAll(steps(Counter::new).step("inc", counter -> counter.value++))
                    .seed(1)
                    .follows(spec));
    assertTrue(
        floor.getMessage().startsWith("spec Counter's action Reset never came up in 1,000 runs"),
        floor.getMessage());
  }

  @Test
  void whatTlcCantCheckFailsSayingWhatTlcSaid() throws IOException {
    var graph = counter("INIT Init\nNEXT Next\n");
    var spec = spec("Counter", graph, (Counter counter) -> Map.of("x", counter.value), any -> true);
    var failure =
        assertThrows(
            IllegalStateException.class,
            () -> forAll(counting(counter -> counter.value++)).seed(1).follows(spec));
    assertTrue(
        failure.getMessage().startsWith("TLC couldn't judge spec Counter's steps: "),
        failure.getMessage());
  }

  /** Switches by name, each on or off: a spec with model values and an action with an argument. */
  private static final String SWITCHES =
      """
      ---- MODULE Switches ----
      CONSTANT Names
      VARIABLE on
      Init == on = [n \\in Names |-> FALSE]
      Flip(n) == on' = [on EXCEPT ![n] = ~on[n]]
      Next == \\E n \\in Names : Flip(n)
      ====
      """;

  @Test
  void stepsWithArgumentsAreJudgedByTheActionTheyName() throws IOException {
    var tla = Files.createDirectories(dir.resolve("switches"));
    Files.writeString(tla.resolve("Switches.tla"), SWITCHES);
    Files.writeString(
        tla.resolve("Switches.cfg"), "CONSTANT Names = {A, B}\nINIT Init\nNEXT Next\n");
    var spec =
        spec(
            "Switches",
            tla.resolve("Switches.dot"),
            (LinkedHashMap<String, Boolean> on) -> Map.of("on", new LinkedHashMap<>(on)),
            any -> true);
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        steps(() -> new LinkedHashMap<>(Map.of("A", false, "B", false)))
                            .step(
                                "flip",
                                elements("A", "B"),
                                (on, name) -> {
                                  on.put(name, !on.get(name));
                                  if (name.equals("B")) {
                                    on.put("A", !on.get("A"));
                                  }
                                }))
                    .seed(1)
                    .follows(spec));
    assertTrue(
        failure
            .getMessage()
            .contains(
                """

                step 1 is not one spec Switches allows: flip("B")
                  allowed on = {A=false, B=true}
                  did     on = {A=true, B=true}
                """),
        failure.getMessage());
  }
}
