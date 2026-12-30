package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Agent;
import io.proptastic.core.Json;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import io.proptastic.core.Store;
import io.proptastic.core.Token;
import io.proptastic.core.TypedChoices;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/** A replay token (decision 226): when a failure prints one, and the one input it runs. */
class ReplayTokenTest {
  @TempDir Path dir;

  @BeforeEach
  void inItsOwnDirectory() {
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, "off");
    // the rerun line is the CLI's, whatever runs these tests
    System.setProperty(Setting.COMMANDS.property(), "proptastic");
  }

  @AfterEach
  void asBefore() {
    for (var setting :
        List.of(
            Setting.REPLAY,
            Setting.TOKENS,
            Setting.DIR,
            Setting.CORPUS,
            Setting.COMMANDS,
            Setting.SEED,
            Setting.TRIES,
            Setting.SHRINK)) {
      System.clearProperty(setting.property());
    }
  }

  /** An order whose class has no source form, so nothing can pin one. */
  private static final class Order {
    private final int held;
    private final boolean open;

    Order(int held, boolean open) {
      this.held = held;
      this.open = open;
    }

    @Override
    public String toString() {
      return held + (open ? " open" : " shut");
    }
  }

  private static final Domain<Order> ORDERS = domain(integers().atLeast(0), booleans(), Order::new);

  private static PropertyFailure failure(Executable property) {
    return assertThrows(PropertyFailure.class, property);
  }

  private static String refusal(Executable property) {
    return assertThrows(IllegalArgumentException.class, property).getMessage();
  }

  private static void replay(String token) {
    System.setProperty(Settings.REPLAY, token);
  }

  private static String printed(Executable property) {
    var out = System.out;
    var bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      property.execute();
    } catch (Throwable failed) {
      throw new AssertionError(failed);
    } finally {
      System.setOut(out);
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }

  /** The last event any property here wrote. */
  private Map<?, ?> event() throws IOException {
    try (var files = Files.walk(dir.resolve("events"))) {
      var file = files.filter(Files::isRegularFile).findFirst().orElseThrow();
      var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
      return (Map<?, ?>) Json.read(lines.get(lines.size() - 1));
    }
  }

  private String token() throws IOException {
    return (String) event().get("token");
  }

  private void small(Order order) {
    assertTrue(order.held < 1000 || order.open);
  }

  @Test
  void anInputWithNoSourceFormHasAReplayLineBeforeItsRerun() throws IOException {
    var report = failure(() -> forAll(ORDERS).check(this::small)).report().lines().toList();
    var token = "pt1_" + token().substring(4, 12) + "_1000_0";
    assertEquals(token, token());
    var only =
        "--only='io.proptastic.ReplayTokenTest"
            + "#anInputWithNoSourceFormHasAReplayLineBeforeItsRerun()'";
    assertEquals(
        "                 replay: proptastic run " + only + " --replay=" + token, report.get(3));
    assertTrue(report.get(4).startsWith("                  rerun: proptastic run " + only));
    assertEquals(5, report.size());
  }

  @Test
  void anInputAPinHoldsHasItsTokenInTheEventAlone() throws IOException {
    var report =
        failure(() -> forAll(integers()).check(number -> assertTrue(number < 1000))).report();
    assertFalse(report.contains("replay:"), report);
    assertTrue(token().matches("pt1_[0-9a-f]{8}_1999"), token());
  }

  @Test
  void aSavedCounterexamplesFailureHasAReplayLineThoughAPinHoldsIt() throws IOException {
    Executable property = () -> forAll(integers()).check(number -> assertTrue(number < 1000));
    failure(property);
    var report = failure(property).report();
    assertTrue(report.contains("failed on its saved counterexample"), report);
    assertTrue(report.contains("\n                 replay: proptastic run "), report);
    assertTrue(report.contains(" --replay=" + token() + "\n"), report);
  }

  @Test
  void aCorpusEntrysFailureHasAReplayLine() {
    System.setProperty(Settings.CORPUS, dir.resolve("corpus").toString());
    System.setProperty(Settings.RECORD, "true");
    try {
      Executable property = () -> forAll(integers()).check(number -> assertTrue(number < 1000));
      failure(property);
      // the corpus's entry fails, not the saved counterexample
      new Store(dir).delete("io.proptastic.ReplayTokenTest#aCorpusEntrysFailureHasAReplayLine()");
      var report = failure(property).report();
      assertTrue(report.contains(" failed after 1 try "), report);
      assertTrue(report.contains("\n                 replay: proptastic run "), report);
    } finally {
      System.clearProperty(Settings.RECORD);
    }
  }

  @Test
  void aTokenTooLongToShowIsInTheEventAlone() throws IOException {
    System.setProperty(Settings.SHRINK, "false");
    var wide = domain(lists(integers()).ofSize(600), Wide::new);
    var report =
        failure(() -> forAll(wide).check(one -> assertTrue(one.numbers.isEmpty()))).report();
    assertFalse(report.contains("replay:"), report);
    assertTrue(token().length() > 1000, token());
    replay(token());
    report = failure(() -> forAll(wide).check(one -> assertTrue(one.numbers.isEmpty()))).report();
    assertFalse(report.contains("replay:"), report);
    assertFalse(report.contains("pin it:"), "no seed drew it: " + report);
  }

  @Test
  void everyFailureHasAReplayLineWhenAsked() throws IOException {
    System.setProperty(Setting.TOKENS.property(), "true");
    var report =
        failure(() -> forAll(integers()).check(number -> assertTrue(number < 1000)))
            .report()
            .lines()
            .toList();
    assertTrue(report.get(2).startsWith("                 pin it: "), report.get(2));
    assertTrue(report.get(3).startsWith("                 replay: "), report.get(3));
    assertTrue(report.get(3).endsWith(" --replay=" + token()), report.get(3));
    assertTrue(report.get(4).startsWith("                  rerun: "), report.get(4));
  }

  @Test
  void aTokenOfAnyLengthIsShownWhenAsked() throws IOException {
    System.setProperty(Setting.TOKENS.property(), "true");
    System.setProperty(Settings.SHRINK, "false");
    var wide = domain(lists(integers()).ofSize(600), Wide::new);
    var report =
        failure(() -> forAll(wide).check(one -> assertTrue(one.numbers.isEmpty()))).report();
    assertTrue(token().length() > 1000, token());
    assertTrue(report.contains(" --replay=" + token() + "\n"), report);
  }

  private static final class Wide {
    private final List<Integer> numbers;

    Wide(List<Integer> numbers) {
      this.numbers = numbers;
    }
  }

  /** Runs the one property `body` checks twice: at random, then the token it left. */
  private static void ordersOver(List<Order> seen, int most) {
    forAll(ORDERS)
        .example(new Order(0, true))
        .check(order -> {
          seen.add(order);
          assertTrue(order.held < most || order.open);
        });
  }

  @Test
  void aTokenRunsItsInputAloneAndFailsUnshrunk() throws IOException {
    var seen = new ArrayList<Order>();
    failure(() -> ordersOver(seen, 1000));
    var token = token();
    seen.clear();
    replay(token);
    System.setProperty(Settings.SEED, "0x5eed");
    var failed = failure(() -> ordersOver(seen, 1000));
    assertEquals("[1000 shut]", seen.toString());
    assertEquals(
        List.of(
            "aTokenRunsItsInputAloneAndFailsUnshrunk failed on the replayed input",
            "  counterexample: order = 1000 shut",
            "          replay: proptastic run"
                + " --only='io.proptastic.ReplayTokenTest"
                + "#aTokenRunsItsInputAloneAndFailsUnshrunk()' --replay="
                + token),
        failed.report().lines().toList());
    var event = event();
    assertEquals("property-failed", event.get("reason"));
    assertEquals(token, event.get("token"));
    assertEquals(false, event.get("shrunk"));
    assertNull(event.get("rerun"));
    assertEquals("0", String.valueOf(event.get("tries")));
  }

  @Test
  void aTokenAPinHoldsStillShowsThePin() throws IOException {
    Executable property = () -> forAll(integers()).check(number -> assertTrue(number < 1000));
    failure(property);
    replay(token());
    var report = failure(property).report().lines().toList();
    assertEquals("  counterexample: number = 1000", report.get(1));
    assertEquals("          pin it: .example(1000)", report.get(2));
    assertTrue(report.get(3).startsWith("          replay: "), report.get(3));
    assertEquals(4, report.size());
  }

  @Test
  void aTokenWhoseInputPassesSaysSoAndChangesNoFile() throws IOException {
    var seen = new ArrayList<Order>();
    failure(() -> ordersOver(seen, 1000));
    var token = token();
    var id = "io.proptastic.ReplayTokenTest#aTokenWhoseInputPassesSaysSoAndChangesNoFile()";
    var saved = Files.readString(new Store(dir).file(id));
    seen.clear();
    replay(token);
    assertEquals(
        "aTokenWhoseInputPassesSaysSoAndChangesNoFile passed on the replayed input\n",
        printed(() -> ordersOver(seen, 1001)));
    assertEquals("[1000 shut]", seen.toString());
    assertEquals(saved, Files.readString(new Store(dir).file(id)));
    var event = event();
    assertEquals("property-passed", event.get("reason"));
    assertEquals(token, event.get("token"));
    assertEquals("1", String.valueOf(event.get("tries")));
    assertEquals("0", String.valueOf(event.get("discarded")));
    assertFalse(event.containsKey("howSure"));
  }

  @Test
  void aPassesEventSaysItsRunAsAnyPassDoes() throws IOException {
    failure(() -> forAll(ORDERS).check(this::small));
    replay(token());
    System.setProperty(Settings.SEED, "0x5eed");
    printed(() -> forAll(ORDERS).check(order -> {}));
    var event = event();
    assertEquals("0x5eed", event.get("seed"));
    assertEquals("0", String.valueOf(event.get("corpus")));
    assertEquals("local", event.get("profile"));
    assertEquals(Map.of(), event.get("statistics"));
    var took = Long.parseLong(String.valueOf(event.get("durationMs")));
    assertTrue(took >= 0 && took < 60_000, "durationMs " + took);
  }

  @Test
  void whatAnAgentReadsFirstSaysItWasReplayed() throws IOException {
    Executable property = () -> forAll(integers()).seed(0x5eed).check(number -> assertTrue(false));
    System.setProperty(Agent.SETTING, "on");
    try {
      assertEquals(
          "proptastic: FAIL · a property failed after 1 try · seed 0x5eed", first(property));
      replay(token());
      assertEquals("proptastic: FAIL · a property failed on the replayed input", first(property));
    } finally {
      System.clearProperty(Agent.SETTING);
    }
  }

  private static String first(Executable property) {
    return failure(property).getMessage().lines().findFirst().orElseThrow();
  }

  @Test
  void aSearchArmedForThePropertyWinsOverAToken() throws IOException {
    failure(() -> forAll(ORDERS).check(this::small));
    replay(token());
    var ran = new AtomicInteger();
    Fuzzing.arm(new Fuzzing.Plan(null, 5, Duration.ZERO, 20, progress -> {}, List.of()));
    forAll(ORDERS).check(order -> ran.incrementAndGet());
    assertTrue(ran.get() > 1, ran + " runs");
  }

  /** Saved choices give a token its length: 12 characters, then 2 for each digit, 3 for a ten. */
  @Test
  void aTokenOfAThousandCharactersIsTheLongestShown() throws IOException {
    System.setProperty(Settings.SHRINK, "false");
    var digits = lists(integers().atLeast(0).atMost(99)).ofSize(494);
    Executable property = () -> forAll(digits).check(numbers -> assertTrue(numbers.isEmpty()));
    failure(property);
    var store = new Store(dir);
    var id = "io.proptastic.ReplayTokenTest#aTokenOfAThousandCharactersIsTheLongestShown()";
    var ones = "1/99" + " 1/99".repeat(493);
    store.save(id, 1, TypedChoices.parse(ones));
    var report = failure(property).report();
    assertEquals(1000, token().length());
    assertTrue(report.contains(" --replay=" + token() + "\n"), report);
    store.save(id, 1, TypedChoices.parse("10/99" + ones.substring(4)));
    report = failure(property).report();
    assertEquals(1001, token().length());
    assertFalse(report.contains("replay:"), report);
  }

  @Test
  void anInputTheCheckNowAssumesAwayIsDiscardedNotPassed() throws IOException {
    var most = new AtomicInteger(Integer.MAX_VALUE);
    Executable property =
        () ->
            forAll(ORDERS)
                .check(order -> {
                  assume(order.held < most.get());
                  small(order);
                });
    failure(property);
    replay(token());
    most.set(1000);
    assertEquals(
        "anInputTheCheckNowAssumesAwayIsDiscardedNotPassed discarded the replayed input: assume()\n",
        printed(property));
    assertEquals("0", String.valueOf(event().get("tries")));
    assertEquals("1", String.valueOf(event().get("discarded")));
  }

  private static String misfit(String token, String test) {
    return "proptastic: the replay token "
        + token.substring(0, 12)
        + "_… doesn't fit "
        + test
        + ": it's from another test, or this one's domains have changed since";
  }

  /** Each domain here draws otherwise than the token says: refused before the check runs. */
  @Test
  void aTokenForOtherDomainsIsRefusedBeforeItsCheckRuns() throws IOException {
    failure(() -> forAll(ORDERS).check(this::small));
    var token = token();
    replay(token);
    var ran = new AtomicInteger();
    var others =
        List.<Domain<?>>of(
            // fewer draws, more draws, and a value past its bound
            integers().atLeast(0),
            domain(integers().atLeast(0), booleans(), booleans(), (held, open, more) -> held),
            domain(integers().atLeast(0).atMost(999), booleans(), Order::new));
    for (var other : others) {
      assertEquals(
          misfit(token, "aTokenForOtherDomainsIsRefusedBeforeItsCheckRuns"),
          refusal(() -> forAll(other).check(value -> ran.incrementAndGet())));
    }
    // the values fit, but not under their bounds
    assertEquals(
        misfit(token, "aTokenForOtherDomainsIsRefusedBeforeItsCheckRuns"),
        refusal(() ->
            forAll(domain(integers().atLeast(0).atMost(5000), booleans(), Order::new))
                .check(value -> ran.incrementAndGet())));
    assertEquals(0, ran.get());
  }

  @Test
  void anotherTestsTokenIsRefusedThoughItsDomainsAreTheSame() {
    var bounds = TypedChoices.parse("1000/" + Integer.MAX_VALUE + " 0/1");
    var test = "anotherTestsTokenIsRefusedThoughItsDomainsAreTheSame";
    var other = Token.of("a.Test#other()", bounds, null).orElseThrow().text();
    replay(other);
    assertEquals(misfit(other, test), refusal(() -> forAll(ORDERS).check(this::small)));
    replay(
        Token.of("io.proptastic.ReplayTokenTest#" + test + "()", bounds, null)
            .orElseThrow()
            .text());
    failure(() -> forAll(ORDERS).check(this::small));
  }

  @Test
  void aTokenNotWholeIsRefused() {
    replay("pt1_50f2b39");
    assertEquals(
        "proptastic: the system property proptastic.replay is pt1_50f2b39, which isn't a whole replay token: copy all"
            + " of it from the failure's replay line, pt1_ and what follows",
        refusal(() -> forAll(ORDERS).check(this::small)));
  }

  @Test
  void aSeedOrSavedInputDoesntRunBesideAToken() throws IOException {
    var seen = new ArrayList<Integer>();
    Executable property =
        () ->
            forAll(integers())
                .check(number -> {
                  seen.add(number);
                  assertTrue(number < 1000);
                });
    failure(property);
    replay(token());
    System.setProperty(Settings.TRIES, "50");
    seen.clear();
    failure(property);
    assertEquals(List.of(1000), seen);
  }

  /** Steps drawn before they run, each amount up to `most`. */
  private static void depositing(AtomicInteger ran, int most) {
    forAll(
            steps(AtomicInteger::new)
                .step(
                    "deposit",
                    integers().atLeast(1).atMost(most),
                    (account, amount) -> {
                      ran.incrementAndGet();
                      account.addAndGet(amount);
                    })
                .invariant("under ten", account -> account.get() < 10))
        .check();
  }

  @Test
  void stepsDrawnUnderOtherBoundsAreRefusedBeforeTheyRun() throws IOException {
    var ran = new AtomicInteger();
    failure(() -> depositing(ran, 20));
    var token = token();
    replay(token);
    ran.set(0);
    assertEquals(
        misfit(token, "stepsDrawnUnderOtherBoundsAreRefusedBeforeTheyRun"),
        refusal(() -> depositing(ran, 21)));
    assertEquals(0, ran.get());
  }

  @Test
  void anotherTestsStepsAreRefusedOnceTheyRan() throws IOException {
    failure(() -> withdrawing(1, false));
    var token = token();
    var other = token.substring(0, 4) + "00000000" + token.substring(12);
    replay(other);
    assertEquals(
        misfit(other, "anotherTestsStepsAreRefusedOnceTheyRan"),
        refusal(() -> withdrawing(1, true)));
  }

  /** A step that takes what the state gives, drawn as the run goes. */
  private static void withdrawing(int fee, boolean fixed) {
    forAll(
            steps(() -> new int[] {10})
                .step(
                    "withdraw",
                    fromState(
                        (int[] account) -> integers().atLeast(0).atMost(Math.max(0, account[0]))),
                    (account, amount) -> account[0] -= amount + (account[0] > amount ? 0 : fee))
                .invariant("not below zero", account -> fixed || account[0] >= 0))
        .check();
  }

  @Test
  void aStatefulRunsTokenReplaysItsStepsAndMayGoOnPastThem() throws IOException {
    failure(() -> withdrawing(1, false));
    replay(token());
    var report = failure(() -> withdrawing(1, false)).report();
    assertTrue(report.contains(" failed on the replayed input\n"), report);
    assertTrue(report.contains("steps:"), report);
    assertEquals(
        "aStatefulRunsTokenReplaysItsStepsAndMayGoOnPastThem passed on the replayed input\n",
        printed(() -> withdrawing(1, true)));
  }

  @Test
  void aLocaleAndZoneAPinCantGiveAreReplayed() throws IOException {
    Executable property =
        () ->
            forAll(integers())
                .ambient()
                .check(number -> assertEquals("I", "i".toUpperCase(Locale.getDefault())));
    var first = failure(property).report();
    assertTrue(first.contains("\n                 replay: proptastic run "), first);
    replay(token());
    var report = failure(property).report().lines().toList();
    assertTrue(report.get(2).startsWith("          locale: "), report.get(2));
    assertTrue(report.get(3).startsWith("            zone: "), report.get(3));
    assertTrue(report.get(4).startsWith("          replay: "), report.get(4));
  }

  @Test
  void aRegionZonesTokenNamesItsTzdbAndSaysWhenItDiffers() throws IOException {
    Executable property =
        () ->
            forAll(elements(1, 2), Proptastic.zones())
                .check((number, zone) -> assertTrue(zone.getRules().isFixedOffset()));
    failure(property);
    var token = token();
    assertTrue(token.endsWith("_tz" + ZoneDomain.tzdb()), token);
    replay(token);
    assertFalse(failure(property).report().contains(" ! "));
    assertEquals(
        "aRegionZonesTokenNamesItsTzdbAndSaysWhenItDiffers passed on the replayed input\n",
        printed(() -> forAll(elements(1, 2), Proptastic.zones()).check((number, zone) -> {})));
    var older = token.replace("_tz" + ZoneDomain.tzdb(), "_tz1999z");
    replay(older);
    var warned =
        "  ! the token was made under tzdb 1999z and replayed under "
            + ZoneDomain.tzdb()
            + ": a zone's rules may have changed, and with them the value its choices draw";
    var report = failure(property).report();
    assertTrue(report.endsWith("\n" + warned), report);
    assertEquals(
        "aRegionZonesTokenNamesItsTzdbAndSaysWhenItDiffers passed on the replayed input\n"
            + warned
            + "\n",
        printed(() -> forAll(elements(1, 2), Proptastic.zones()).check((number, zone) -> {})));
  }
}
