package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.Store;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/** The chain end to end, as a JUnit test runs it. */
class PropertyTest {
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
    System.clearProperty(Settings.SHRINK);
  }

  /** proptastic's block of the failure {@code property} throws, line by line. */
  private static String[] lines(Executable property) {
    return assertThrows(PropertyFailure.class, property).report().split("\\R");
  }

  @Test
  void aFailureReadsAsTheVocabularySays() {
    var said =
        lines(
            () ->
                forAll(lists(integers()))
                    .seed(0x5eed)
                    .check(xs -> assertEquals(xs.size(), new TreeSet<>(xs).size())));
    assertEquals(3, said.length);
    assertTrue(
        said[0].matches(
            "aFailureReadsAsTheVocabularySays failed after \\d+ tries? \\(seed 0x5eed\\)"),
        said[0]);
    assertEquals("  shrunk counterexample: xs = [0, 0]", said[1]);
    assertEquals("                 pin it: .example(List.of(0, 0))", said[2]);
  }

  @Test
  void severalInputsAreNamedAndPinnedInOrder() {
    var said =
        lines(
            () ->
                forAll(integers(), longs()).seed(1).check((low, high) -> assertTrue(low <= high)));
    assertEquals("  shrunk counterexample: low = 1, high = 0", said[1]);
    assertEquals("                 pin it: .example(/* low */ 1, /* high */ 0L)", said[2]);
  }

  @Test
  void sixDomainsWork() {
    var seen = new AtomicInteger();
    forAll(integers(), longs(), doubles(), booleans(), strings(), lists(integers()))
        .tries(5)
        .allow("nondeterministic", "counts its checks")
        .check((first, second, third, fourth, fifth, sixth) -> seen.incrementAndGet());
    assertEquals(5, seen.get());
  }

  @Test
  void examplesRunFirstDontCountAndNeverShrink() {
    var seen = new ArrayList<List<Integer>>();
    forAll(lists(integers()))
        .example(List.of(9, 9))
        .tries(10)
        .seed(3)
        .allow("nondeterministic", "counts its checks")
        .check(seen::add);
    assertEquals(11, seen.size());
    assertEquals(List.of(9, 9), seen.get(0));

    var said =
        lines(
            () ->
                forAll(lists(integers()))
                    .example(List.of(1, 2))
                    .example(List.of(5, 3))
                    .via("issue 7")
                    .check(xs -> assertEquals(new TreeSet<>(xs).stream().toList(), xs)));
    assertEquals(
        "examplesRunFirstDontCountAndNeverShrink failed on example 2 of 2 (via \"issue 7\")",
        said[0]);
    assertEquals("  counterexample: xs = [5, 3]", said[1]);
    assertEquals(2, said.length); // no pin line: it's pinned already
  }

  @Test
  void viaNeedsAnExample() {
    assertThrows(IllegalStateException.class, () -> forAll(integers()).via("nowhere"));
  }

  @Test
  void assumptionsDiscardTries() {
    var counted = new AtomicInteger();
    forAll(integers())
        .tries(50)
        .allow("nondeterministic", "counts its checks")
        .check(
            number -> {
              assume(number % 2 == 0);
              assumeTrue(number != 2); // JUnit's own discard too
              counted.incrementAndGet();
              assertEquals(0, number % 2);
            });
    assertEquals(50, counted.get());
    assertThrows(
        IllegalStateException.class, () -> forAll(integers()).check(number -> assume(false)));
  }

  @Test
  void shrinkingCanBeTurnedOffFromOutside() {
    System.setProperty(Settings.SHRINK, "false");
    var said = lines(() -> forAll(integers()).seed(4).check(number -> assertTrue(number < 1000)));
    assertTrue(said[1].startsWith("  counterexample: number = "), said[1]);
    assertTrue(said[2].startsWith("          pin it: .example("), said[2]);
    assertFalse(said[1].equals("  counterexample: number = 1000"));
  }

  @Test
  void aValueWithNoSourceFormPinsTheSeed() {
    var said =
        lines(
            () ->
                forAll(integers().map(number -> new Object()))
                    .seed(0x5eed)
                    .check(object -> fail()));
    assertEquals("          fails for any: object", said[2]);
    assertEquals(
        "                 pin it: .seed(0x5eed)  // no source form for this input", said[3]);
  }

  @Test
  void aMethodReferenceIsNamedToo() {
    var said = lines(() -> forAll(integers()).seed(5).check(this::small));
    assertEquals("  shrunk counterexample: number = 10", said[1]);
  }

  private void small(int number) {
    assertTrue(number < 10);
  }

  @Test
  void aCounterexampleReplaysFirstThenGoes() throws Exception {
    System.setProperty(Settings.REPLAY, "true");
    assertThrows(
        PropertyFailure.class,
        () -> forAll(integers()).seed(6).check(number -> assertTrue(number < 7)));
    try (var files = Files.list(dir.resolve("counterexamples"))) {
      assertEquals(1, files.count());
    }
    // a fresh seed can't find x >= 7 in one try often; the saved choices find it at once
    var said = lines(() -> forAll(integers()).tries(0).check(number -> assertTrue(number < 7)));
    assertTrue(said[0].endsWith("failed on its saved counterexample (seed 0x6)"), said[0]);
    assertEquals("  shrunk counterexample: number = 7", said[1]);
    forAll(integers()).tries(0).check(number -> {});
    try (var files = Files.list(dir.resolve("counterexamples"))) {
      assertEquals(0, files.count());
    }
  }

  /** A saved counterexample that fails, then passes when run again, says it was the saved one. */
  @Test
  void aFlakySavedCounterexampleSaysItWasTheSavedOne() {
    System.setProperty(Settings.REPLAY, "true");
    assertThrows(
        PropertyFailure.class,
        () -> forAll(integers()).seed(6).check(number -> assertTrue(number < 7)));
    var calls = new int[1];
    var said = lines(() -> forAll(integers()).tries(0).check(number -> assertTrue(++calls[0] > 1)));
    assertTrue(
        said[0].endsWith(
            "failed on its saved counterexample, then passed when it ran again (seed 0x6)"),
        said[0]);
  }

  /**
   * A counterexample keeps the id it was first saved with (decision 67): the test renamed, its file
   * carried to the new name and replayed, the file and the event keep that id, not the new name's.
   */
  @Test
  void aRenamedTestKeepsItsCounterexamplesId() throws Exception {
    System.setProperty(Settings.REPLAY, "true");
    var store = new Store(dir);
    assertThrows(PropertyFailure.class, () -> new BeforeRename().big());
    var before = store.load(BeforeRename.ID).orElseThrow();
    Files.move(before.file(), store.file(AfterRename.ID));
    assertThrows(PropertyFailure.class, () -> new AfterRename().big());
    var after = store.load(AfterRename.ID).orElseThrow();
    assertEquals(before.id(), after.id());
    assertEquals(before.choices(), after.choices());
    assertNotEquals(Store.hash(AfterRename.ID, after.choices().text()), after.id());
    try (var events = Files.list(dir.resolve("events"))) {
      var event =
          Files.readString(
              events
                  .filter(file -> file.getFileName().toString().contains("AfterRename"))
                  .findFirst()
                  .orElseThrow());
      assertTrue(event.contains(before.id()), event);
    }
  }

  private static final class BeforeRename {
    static final String ID = BeforeRename.class.getName() + "#big()";

    @Property
    void big() {
      forAll(integers()).seed(6).check(number -> assertTrue(number < 7));
    }
  }

  private static final class AfterRename {
    static final String ID = AfterRename.class.getName() + "#big()";

    @Property
    void big() {
      forAll(integers()).tries(0).check(number -> assertTrue(number < 7));
    }
  }

  /**
   * The random stream hangs on the test method's signature only: a renamed class draws the same.
   */
  @Test
  void aRenamedClassGetsTheSameInputs() {
    var first = new ArrayList<List<Integer>>();
    var second = new ArrayList<List<Integer>>();
    new Original().same(first);
    new Original__m7().same(second);
    assertEquals(first, second);
    var other = new ArrayList<List<Integer>>();
    new Original().other(other);
    assertFalse(first.equals(other));
  }

  /** Marks a method as a test, by its simple name, without JUnit running it. */
  @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
  @interface Property {}

  private static final class Original {
    @Property
    void same(List<List<Integer>> seen) {
      forAll(lists(integers())).seed(7).tries(20).check(seen::add);
    }

    @Property
    void other(List<List<Integer>> seen) {
      forAll(lists(integers())).seed(7).tries(20).check(seen::add);
    }
  }

  // Named as mutastic names a mutant's copy of a test class, which is what this stands for.
  @SuppressWarnings("IdentifierName")
  private static final class Original__m7 {
    @Property
    void same(List<List<Integer>> seen) {
      forAll(lists(integers())).seed(7).tries(20).check(seen::add);
    }
  }

  private static void fail() {
    throw new AssertionError("no");
  }
}
