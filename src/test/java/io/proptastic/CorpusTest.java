package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.atMost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.proptastic.core.Corpus;
import io.proptastic.core.FileName;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The corpus, budgets and profiles, end to end. */
class CorpusTest {
  @TempDir Path dir;

  private Path corpus;

  @BeforeEach
  void quietly() {
    corpus = dir.resolve("corpus");
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, corpus.toString());
    System.setProperty(Settings.SHRINK, "false");
  }

  @AfterEach
  void asBefore() {
    for (var key :
        List.of(
            Settings.REPLAY,
            Settings.DIR,
            Settings.CORPUS,
            Settings.SHRINK,
            Settings.RECORD,
            Settings.REKEY,
            Settings.TRIES,
            Settings.BUDGET,
            Settings.LOG,
            Settings.PROFILE)) {
      System.clearProperty(key);
    }
  }

  /** A failure is recorded, unshrunk; the next run tries it first, so it fails on try 1. */
  @Test
  void aRecordedFailureIsTriedFirst() {
    System.setProperty(Settings.RECORD, "true");
    var first = assertThrows(PropertyFailure.class, this::needsA7);
    assertTrue(first.getMessage().contains("failed after "), first.getMessage());
    var entries =
        Corpus.of(corpus, "io.proptastic.CorpusTest#aRecordedFailureIsTriedFirst()").entries();
    assertEquals(1, entries.size());

    var again = assertThrows(PropertyFailure.class, this::needsA7);
    assertTrue(again.getMessage().contains("failed after 1 try"), again.getMessage());
    // the same input is the same entry
    assertEquals(
        1,
        Corpus.of(corpus, "io.proptastic.CorpusTest#aRecordedFailureIsTriedFirst()")
            .entries()
            .size());
  }

  /** A search says its find is new, then, with the corpus alone, that it isn't (decision 199). */
  @Test
  void aSearchSaysWhenItsFailureWasInTheCorpus() throws IOException {
    System.setProperty(Settings.RECORD, "true");
    assertThrows(PropertyFailure.class, this::searchForA7);
    assertThat(event()).contains("\"fromCorpus\":false");
    assertThrows(PropertyFailure.class, this::searchForA7);
    assertThat(event()).contains("\"fromCorpus\":true");
  }

  private void searchForA7() {
    Fuzzing.arm(new Fuzzing.Plan(null, 3, Duration.ZERO, 1_000, progress -> {}, List.of()));
    needsA7();
  }

  /** The only event under the directory, without its spaces. */
  private String event() throws IOException {
    try (var files = Files.list(dir.resolve("events"))) {
      return Files.readString(files.toList().get(0)).replace(" ", "");
    }
  }

  /**
   * Tries 0 is a replay (decision 53): the corpus entries run, even where they'd count among the
   * tries, and no new input is drawn.
   */
  @Test
  void triesZeroRunsTheCorpusAndDrawsNothing() {
    System.setProperty(Settings.RECORD, "true");
    assertThrows(PropertyFailure.class, this::needsA7);
    System.clearProperty(Settings.RECORD);
    System.setProperty(Settings.TRIES, "0");
    var replayed = assertThrows(PropertyFailure.class, this::needsA7);
    assertTrue(replayed.getMessage().contains("failed after 1 try"), replayed.getMessage());
    var drawn = new ArrayList<Integer>();
    // a corpus of its own, which is empty
    forAll(integers()).id("nothing-kept").seed(1).check(drawn::add);
    assertEquals(List.of(), drawn);
  }

  /**
   * Tries 0 draws nothing new even when a corpus entry is discarded (decision 53): the entry's
   * place isn't taken by a random try.
   */
  @Test
  void triesZeroDrawsNothingInADiscardedEntrysPlace() {
    var kept =
        Corpus.of(
            corpus, "io.proptastic.CorpusTest#triesZeroDrawsNothingInADiscardedEntrysPlace()");
    kept.add(TypedChoices.parse("1/1 1000/4294967295 0/1"), "x", "d");
    System.setProperty(Settings.TRIES, "0");
    var checked = new ArrayList<List<Integer>>();
    forAll(lists(integers()))
        .seed(1)
        .check(xs -> {
          checked.add(xs);
          assume(xs.isEmpty());
        });
    assertEquals(1, checked.size(), checked.toString());
  }

  private void needsA7() {
    forAll(lists(integers().atLeast(0).atMost(9))).seed(1).check(xs -> assertTrue(!xs.contains(7)));
  }

  /** An entry's file holds its choices and its input, named by the hash of the choices. */
  @Test
  void anEntryIsContentAddressed() throws Exception {
    var kept = Corpus.of(corpus, "p()");
    var choices = TypedChoices.of(new long[] {1, 7, 0}, new long[] {1, 9, 1});
    assertTrue(kept.add(choices, "xs = [7]", "d1"));
    assertTrue(!kept.add(choices, "xs = [7]", "d1"));
    var file = kept.dir().resolve(Corpus.hash(choices) + ".txt");
    assertEquals(
        List.of(Corpus.HEADER, "choices=1/1 7/9 0/1", "domain=d1", "input=xs = [7]"),
        Files.readAllLines(file));
    // found again under other domains: re-stamped, still one entry
    assertTrue(kept.add(choices, "xs = [7]", "d2"));
    assertEquals(1, kept.entries().size());
    assertEquals("d2", kept.entries().get(0).domain());
  }

  /**
   * Two properties with one signature in two classes have a corpus each; mutastic's copy shares.
   */
  @Test
  void theKeyIsTheClassAndSignatureOrTheId() {
    var first = Corpus.key("com.example.AProperties", "roundTrip()", java.util.Optional.empty());
    var second = Corpus.key("com.example.BProperties", "roundTrip()", java.util.Optional.empty());
    var copy = Corpus.key("com.example.AProperties__m7", "roundTrip()", java.util.Optional.empty());
    assertTrue(!Corpus.of(corpus, first).dir().equals(Corpus.of(corpus, second).dir()));
    assertEquals(Corpus.of(corpus, first).dir(), Corpus.of(corpus, copy).dir());
    assertEquals("id.fields", Corpus.key("Anything", "any()", java.util.Optional.of("fields")));
  }

  /** A way to route an order, with no toString of its own: it prints as Object's, by identity. */
  interface Route {}

  /** A route of its own class, as a project's strategies are. */
  static final class Fast implements Route {}

  /** Another. */
  static final class Slow implements Route {}

  /**
   * Elements that print as Object's toString, by an identity hash that differs on every run, keep
   * the key file as it was: a committed corpus isn't changed by running it.
   */
  @Test
  void elementsWithoutAToStringKeepTheirKey() throws Exception {
    var first = routesKeyFile();
    var second = routesKeyFile();
    assertEquals(first, second);
    assertTrue(!first.contains("@"), first);
    // a lambda's class is named by where the JVM put it, so it isn't in the key either
    Runnable lambda = () -> {};
    assertEquals(elements(lambda).shape(), elements((Runnable) () -> {}).shape());
    // values that print themselves are keyed as they always were, so no entry goes stale
    assertEquals(
        "elements(2:" + Integer.toHexString("[buy, sell]".hashCode()) + ")",
        elements("buy", "sell").shape());
  }

  /** A run of a property over two fresh routes, as each run makes them: its key file after. */
  private String routesKeyFile() throws Exception {
    forAll(elements(new Fast(), new Slow()))
        .id("routes")
        .check(route -> assertTrue(route instanceof Fast || route instanceof Slow));
    return Files.readString(Corpus.of(corpus, "id.routes").dir().resolve("property.txt"));
  }

  /** A property's .id keys its corpus, so the test's name doesn't: a rename keeps the entries. */
  @Test
  void anIdKeepsTheCorpusThroughARename() throws Exception {
    System.setProperty(Settings.RECORD, "true");
    assertThrows(PropertyFailure.class, () -> idFind(5));
    System.clearProperty(Settings.RECORD);
    assertEquals(1, Corpus.of(corpus, "id.nines").entries().size());
    try (var dirs = Files.list(corpus)) {
      assertEquals(
          List.of(FileName.of("id.nines")),
          dirs.map(path -> path.getFileName().toString()).toList());
    }
    var again = assertThrows(PropertyFailure.class, () -> idFind(6));
    assertTrue(again.getMessage().contains("failed after 1 try"), again.getMessage());
  }

  private void idFind(long seed) {
    forAll(integers().atLeast(0).atMost(999))
        .id("nines")
        .seed(seed)
        .tries(5000)
        .check(number -> assertTrue(number != 999));
  }

  /** A changed domain marks an entry stale: it still replays, and catching re-stamps it. */
  @Test
  void aChangedDomainMarksEntriesStale() {
    var shape = integers().atLeast(0).atMost(9).shape();
    assertEquals("integers[0,9]", shape);
    assertEquals("lists(strings[0,100])[0,3]", lists(strings()).ofSize(atMost(3)).shape());
    assertEquals(
        "map(integers[0,9])", integers().atLeast(0).atMost(9).map(number -> number + 1).shape());
    var kept = Corpus.of(corpus, "k");
    kept.add(TypedChoices.parse("3/9"), "x = 3", Corpus.fingerprint(shape));
    var entry = kept.entries().get(0);
    assertTrue(!entry.staleUnder(Corpus.fingerprint(shape)));
    assertTrue(entry.staleUnder(Corpus.fingerprint(integers().atLeast(0).atMost(19).shape())));
  }

  /**
   * With re-keying on, a stale entry whose choices still decode the same under the domains as they
   * are now is written again under them, its input kept; one whose bounds changed stays stale.
   */
  @Test
  void staleEntriesThatStillDecodeAreRekeyed() throws Exception {
    var domain = integers().atLeast(0).atMost(9).filter(number -> number != 7);
    var now = Corpus.fingerprint(domain.shape());
    var kept = Corpus.of(corpus, "id.rekey");
    kept.add(TypedChoices.parse("3/9"), "x = 3", "0123456789abcdef");
    kept.add(TypedChoices.parse("3/19"), "x = 3", "0123456789abcdef");
    kept.add(TypedChoices.parse("7/9"), "x = 7", "0123456789abcdef");
    kept.add(TypedChoices.parse("3/9 1/1"), "x = 3", "0123456789abcdef");
    System.setProperty(Settings.REKEY, "true");
    forAll(domain).id("rekey").tries(0).check(number -> assertTrue(number < 10));
    var fresh = kept.entries().stream().filter(entry -> !entry.staleUnder(now)).toList();
    assertEquals(1, fresh.size(), kept.entries().toString());
    assertEquals(TypedChoices.parse("3/9"), fresh.get(0).choices());
    var file = kept.dir().resolve(fresh.get(0).hash() + ".txt");
    assertTrue(Files.readString(file).endsWith("domain=" + now + "\ninput=x = 3\n"));
  }

  /** A property that fails on its example is re-keyed all the same: re-keying comes first. */
  @Test
  void aFailingPropertyIsRekeyedFirst() {
    var domain = integers().atLeast(0).atMost(9);
    var kept = Corpus.of(corpus, "id.failing");
    kept.add(TypedChoices.parse("3/9"), "x = 3", "0123456789abcdef");
    System.setProperty(Settings.REKEY, "true");
    assertThrows(
        PropertyFailure.class,
        () -> forAll(domain).id("failing").example(1).tries(0).check(number -> assertTrue(false)));
    assertTrue(!kept.entries().get(0).staleUnder(Corpus.fingerprint(domain.shape())));
  }

  /** Without re-keying, a run leaves stale entries as they are. */
  @Test
  void staleEntriesStayStaleUnlessRekeyingIsOn() {
    var domain = integers().atLeast(0).atMost(9);
    var kept = Corpus.of(corpus, "id.left");
    kept.add(TypedChoices.parse("3/9"), "x = 3", "0123456789abcdef");
    forAll(domain).id("left").tries(0).check(number -> assertTrue(number < 10));
    assertTrue(kept.entries().get(0).staleUnder(Corpus.fingerprint(domain.shape())));
  }

  /** Entries replay in shortlex order, count toward tries, and a random try they ran is skipped. */
  @Test
  void entriesCountTowardTriesAndArentRunTwice() {
    var seen = new ArrayList<List<Integer>>();
    // what the first three random tries draw, with no corpus
    System.setProperty(Settings.CORPUS, "off");
    forAll(lists(integers()))
        .seed(3)
        .tries(3)
        .allow("nondeterministic", "counts its checks")
        .check(seen::add);
    var random = List.copyOf(seen);
    // the second of them, recorded as a failure
    System.setProperty(Settings.CORPUS, corpus.toString());
    System.setProperty(Settings.RECORD, "true");
    assertThrows(
        PropertyFailure.class,
        () ->
            forAll(lists(integers()))
                .seed(3)
                .tries(3)
                .check(xs -> assertTrue(!xs.equals(random.get(1)))));
    System.clearProperty(Settings.RECORD);
    seen.clear();
    forAll(lists(integers()))
        .seed(3)
        .tries(3)
        .allow("nondeterministic", "counts its checks")
        .check(seen::add);
    // the entry first, then the random tries without the one it ran: the same three inputs
    assertEquals(List.of(random.get(1), random.get(0), random.get(2)), seen);
  }

  /** In the pr profile every entry runs, then the chain's tries, or PROPTASTIC_TRIES. */
  @Test
  void thePrProfileRunsTheCorpusThenThePropertysTries() {
    var kept =
        Corpus.of(
            corpus, "io.proptastic.CorpusTest#thePrProfileRunsTheCorpusThenThePropertysTries()");
    for (int i = 0; i < 4; i++) {
      kept.add(TypedChoices.parse("1/1 " + (1000 + i) + "/4294967295 0/1"), "x", "d");
    }
    System.setProperty(Settings.PROFILE, "pr");
    var count = new int[1];
    forAll(lists(integers()))
        .tries(500)
        .allow("nondeterministic", "counts its checks")
        .check(xs -> count[0]++);
    assertEquals(4 + 500, count[0]);
    System.setProperty(Settings.TRIES, "2");
    count[0] = 0;
    forAll(lists(integers()))
        .tries(500)
        .allow("nondeterministic", "counts its checks")
        .check(xs -> count[0]++);
    assertEquals(4 + 2, count[0]);
  }

  /** The nightly profile tries ten times as long and records what it finds. */
  @Test
  void theNightlyProfileTriesLongerAndRecords() {
    System.setProperty(Settings.PROFILE, "nightly");
    var count = new int[1];
    forAll(integers())
        .tries(7)
        .allow("nondeterministic", "counts its checks")
        .check(number -> count[0]++);
    assertEquals(70, count[0]);
    assertThrows(PropertyFailure.class, this::nightlyFind);
    assertEquals(
        1,
        Corpus.of(corpus, "io.proptastic.CorpusTest#theNightlyProfileTriesLongerAndRecords()")
            .entries()
            .size());
  }

  private void nightlyFind() {
    forAll(integers().atLeast(0).atMost(999)).seed(5).check(number -> assertTrue(number != 999));
  }

  /**
   * A budget spent before the first try still runs it (decision 213), says on stderr how few of how
   * many tries it ran, and logs the run as one the budget ended. A nanosecond is gone before any
   * try starts.
   */
  @Test
  void aBudgetSpentBeforeTheFirstTrySaysSoAndLogsIt() throws IOException {
    System.setProperty(Settings.BUDGET, "PT0.000000001S");
    var log = dir.resolve("runs.tsv");
    System.setProperty(Settings.LOG, log.toString());
    var said = stderr(() -> forAll(integers()).tries(1_000).check(number -> {}));
    assertThat(said).endsWith(" passed 1 of 1,000 tries before its budget of 0s ran out\n");
    assertEquals("budget", List.of(Files.readString(log).split("\t", -1)).get(3));
  }

  @Test
  void aBudgetSpentBeforeAPropertysOneTryCutsNothing() {
    System.setProperty(Settings.BUDGET, "PT0.000000001S");
    var said = stderr(() -> forAll(integers()).tries(1).check(number -> {}));
    assertThat(said).isEmpty();
  }

  /** A pass has always checked something, so what always fails fails (decision 213). */
  @Test
  void aBudgetSpentBeforeTheFirstTryStillFindsAFailure() {
    System.setProperty(Settings.BUDGET, "PT0.000000001S");
    assertThat(assertThrows(PropertyFailure.class, CorpusTest::alwaysFails))
        .hasMessageContaining("after 1 try");
  }

  private static void alwaysFails() {
    forAll(integers()).check(number -> fail("always fails"));
  }

  @Test
  void aBudgetIsSpentOnceTheTimeIsPastIt() {
    assertThat(Runner.past(100, 99)).isFalse();
    assertThat(Runner.past(100, 100)).isFalse();
    assertThat(Runner.past(100, 101)).isTrue();
    // the clock may wrap round between the two
    assertThat(Runner.past(Long.MAX_VALUE, Long.MIN_VALUE)).isTrue();
  }

  @Test
  void aDiscardedTryIsNotTheOneABudgetLeaves() {
    System.setProperty(Settings.BUDGET, "PT0.000000001S");
    var count = new int[1];
    forAll(integers())
        .allow("nondeterministic", "counts its checks")
        .check(number -> assume(++count[0] > 3));
    assertEquals(4, count[0]);
  }

  @Test
  void aPassWithinItsBudgetIsLoggedAsPassed() throws IOException {
    var log = dir.resolve("runs.tsv");
    System.setProperty(Settings.LOG, log.toString());
    forAll(integers()).tries(10).check(number -> {});
    assertEquals("passed", List.of(Files.readString(log).split("\t", -1)).get(3));
  }

  /** Every way an exhaustive property draws wasn't tried when its budget ran out first. */
  @Test
  void anExhaustivePropertyWhoseBudgetRanOutDoesntSayItTriedEveryWay() {
    System.setProperty(Settings.BUDGET, "PT0.000000001S");
    var printed = stdout(() -> forAll(booleans()).exhaustively().check(flag -> {}));
    // nor, of the one way it ran, "the 1 way it draws"
    assertThat(printed).doesNotContain("it draws");
  }

  private static String stdout(Runnable run) {
    var out = new ByteArrayOutputStream();
    var was = System.out;
    System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    try {
      run.run();
    } finally {
      System.setOut(was);
    }
    return out.toString(StandardCharsets.UTF_8);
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
   * A domain of one value, already a corpus entry: every random try would run it again, so after as
   * many of those as the discards allowed the tries end, the entry run once.
   */
  @Test
  void aDomainWithNothingLeftButItsEntryEndsItsTries() {
    System.setProperty(Settings.RECORD, "true");
    assertThrows(PropertyFailure.class, () -> onlyFive(number -> assertTrue(number < 5)));
    System.clearProperty(Settings.RECORD);
    var checked = new int[1];
    onlyFive(number -> checked[0]++);
    assertEquals(1, checked[0]);
  }

  private static void onlyFive(Property1.Check<Integer> check) {
    forAll(integers().atLeast(5).atMost(5))
        .seed(3)
        .tries(100)
        .allow("nondeterministic", "counts its checks")
        .check(check);
  }

  @Test
  void budgetsReadAsPeopleWriteThem() {
    assertEquals(Duration.ofMillis(500), Settings.parseDuration("500ms"));
    assertEquals(Duration.ofSeconds(2), Settings.parseDuration("2s"));
    assertEquals(Duration.ofMinutes(1), Settings.parseDuration("1m"));
    assertEquals(Duration.ofSeconds(2), Settings.parseDuration("PT2S"));
    assertThrows(IllegalArgumentException.class, () -> Settings.parseDuration("2 seconds"));
  }

  /** The corpus can be turned off: a recorded failure isn't tried first then. */
  @Test
  void theCorpusCanBeTurnedOff() {
    System.setProperty(Settings.RECORD, "true");
    assertThrows(PropertyFailure.class, this::offFind);
    System.setProperty(Settings.CORPUS, "off");
    var off = assertThrows(PropertyFailure.class, this::offFind);
    assertTrue(!off.getMessage().contains("failed after 1 try"), off.getMessage());
  }

  private void offFind() {
    forAll(integers().atLeast(0).atMost(99))
        .seed(9)
        .tries(2000)
        .check(number -> assertTrue(number != 42));
  }
}
