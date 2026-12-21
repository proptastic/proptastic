package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Events;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the explain phase says of a shrunk counterexample beyond decision 60's draws: a part of a
 * value that didn't matter left out (decision 192), and a draw said by an earlier one it follows
 * (decision 193). The pin line keeps every value. Each sets {@code PROPTASTIC_REDRAWS} to its
 * default, as a run of mutastic's turns it off.
 */
class PartsAndRelationsTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, "off");
    System.setProperty(Settings.REDRAWS, "20");
  }

  @AfterEach
  void asBefore() {
    for (var key :
        List.of(Settings.REPLAY, Settings.DIR, Settings.CORPUS, Settings.REDRAWS, Events.SETTING)) {
      System.clearProperty(key);
    }
  }

  private static String report(Runnable property) {
    return assertThrows(PropertyFailure.class, property::run).report();
  }

  /** The counterexample line of `report`, after its key. */
  private static String counterexample(String report) {
    return report
        .lines()
        .filter(line -> line.contains("counterexample: "))
        .map(line -> line.substring(line.indexOf("counterexample: ") + 16))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no counterexample in " + report));
  }

  /** The pin line of `report`. */
  private static String pin(String report) {
    return report
        .lines()
        .filter(line -> line.contains(".example("))
        .map(String::strip)
        .findFirst()
        .orElseThrow(() -> new AssertionError("no pin in " + report));
  }

  /** The report of a failure under `PROPTASTIC_REDRAWS=0`, which turns the checks off. */
  private static String off(Runnable property) {
    System.setProperty(Settings.REDRAWS, "0");
    try {
      return report(property);
    } finally {
      System.setProperty(Settings.REDRAWS, "20");
    }
  }

  private static void equal() {
    forAll(integers(), integers()).seed(0x5eedL).check((a, b) -> assertTrue(!a.equals(b)));
  }

  @Test
  void anEqualDrawIsSaidByTheEarlier() {
    var said = report(PartsAndRelationsTest::equal);
    assertThat(counterexample(said)).isEqualTo("a = 0, b = a");
    assertThat(pin(said)).isEqualTo("pin it: .example(/* a */ 0, /* b */ 0)");
    var plain = off(PartsAndRelationsTest::equal);
    assertThat(counterexample(plain)).isEqualTo("a = 0, b = 0");
    assertThat(pin(plain)).isEqualTo(pin(said));
  }

  @Test
  void aDrawOneMoreOneLessOrNegatedIsSaidByTheEarlier() {
    var next =
        report(() ->
            forAll(integers(), integers()).seed(0x5eedL).check((a, b) -> assertTrue(b != a + 1)));
    assertThat(counterexample(next)).isEqualTo("a = 0, b = a + 1");
    var previous =
        report(() ->
            forAll(integers(), integers()).seed(0x5eedL).check((a, b) -> assertTrue(b != a - 1)));
    assertThat(counterexample(previous)).isEqualTo("a = 0, b = a - 1");
    var negated =
        report(() ->
            forAll(integers(), integers())
                .seed(0x5eedL)
                .check((a, b) -> assertTrue(a == 0 || b != -a)));
    assertThat(counterexample(negated)).isEqualTo("a = 1, b = -a");
  }

  /** `a = 1000, b = a` would read as failing for any `a`, which it doesn't. */
  @Test
  void aRelationThatHoldsOnlyForSomeValuesIsNotSaid() {
    var said =
        report(() ->
            forAll(integers(), integers())
                .seed(0x5eedL)
                .check((a, b) -> assertTrue(!a.equals(b) || a < 1000)));
    assertThat(counterexample(said)).isEqualTo("a = 1000, b = 1000");
  }

  /** The draws, of two types, of a property that fails when they're equal as numbers. */
  private static void intAndLong() {
    forAll(integers(), longs())
        .seed(0x5eedL)
        .check((a, b) -> assertTrue(a.longValue() != b));
  }

  @Test
  void drawsOfOtherTypesAreNotRelated() {
    assertThat(counterexample(report(PartsAndRelationsTest::intAndLong)))
        .isEqualTo("a = 0, b = 0");
  }

  private static final Property2.Check<Integer, Integer> UNEQUAL =
      new Property2.Check<>() {
        @Override
        public void check(Integer a, Integer b) {
          assertTrue(!a.equals(b));
        }
      };

  /** An anonymous class's parameters have no names proptastic can read. */
  @Test
  void drawsWithoutNamesAreNotRelated() {
    var unnamed = report(() -> forAll(integers(), integers()).seed(0x5eedL).check(UNEQUAL));
    assertThat(counterexample(unnamed)).isEqualTo("0, 0");
    var oneNamed =
        report(() -> forAll(integers().named("a"), integers()).seed(0x5eedL).check(UNEQUAL));
    assertThat(counterexample(oneNamed)).isEqualTo("a = 0, 0");
    var bothNamed =
        report(() ->
            forAll(integers().named("a"), integers().named("b")).seed(0x5eedL).check(UNEQUAL));
    assertThat(counterexample(bothNamed)).isEqualTo("a = 0, b = a");
  }

  @Test
  void textIsRelatedOnlyWhenEqual() {
    var said =
        report(() ->
            forAll(strings(), strings()).seed(0x5eedL).check((a, b) -> assertTrue(!a.equals(b))));
    assertThat(counterexample(said)).isEqualTo("a = \"\", b = a");
  }

  @Test
  void aDrawIsSaidByTheFirstEarlierOneItFollows() {
    var said =
        report(() ->
            forAll(integers(), integers(), integers())
                .seed(0x5eedL)
                .check((a, b, c) -> assertTrue(c != a + 1 || b != 7)));
    assertThat(counterexample(said)).isEqualTo("a = 0, b = 7, c = a + 1");
  }

  @Test
  void aDrawThatDidntMatterIsNotRelated() {
    var said =
        report(() ->
            forAll(integers(), integers(), integers())
                .seed(0x5eedL)
                .check((a, b, c) -> assertTrue(a != 0)));
    assertThat(counterexample(said)).isEqualTo("a = 0, b = 0, c = 0");
    assertThat(said).contains("fails for any: b, c\n");
  }

  /** At most four relations are checked: a fifth draw equal to the others is said as it is. */
  @Test
  void atMostFourRelationsAreChecked() {
    var said =
        report(() ->
            forAll(integers(), integers(), integers(), integers(), integers())
                .seed(0x5eedL)
                .check((a, b, c, d, e) -> assertFalse(a == b && b == c && c == d && d == e)));
    assertThat(counterexample(said)).isEqualTo("a = 0, b = a, c = a, d = a, e = 0");
  }

  /** The third element of a list of numbers, 0. */
  private static void thirdIsZero() {
    forAll(lists(integers().atLeast(0).atMost(255)))
        .seed(0x5eedL)
        .check(xs -> assertTrue(xs.size() < 3 || xs.get(2) != 0));
  }

  @Test
  void elementsThatDidntMatterAreLeftOut() {
    var said = report(PartsAndRelationsTest::thirdIsZero);
    assertThat(counterexample(said)).isEqualTo("xs = [_, _, 0]");
    assertThat(pin(said)).isEqualTo("pin it: .example(List.of(0, 0, 0))");
    assertThat(counterexample(off(PartsAndRelationsTest::thirdIsZero)))
        .isEqualTo("xs = [0, 0, 0]");
  }

  @Test
  void anElementThatMattersIsKept() {
    var said =
        report(() ->
            forAll(lists(integers().atLeast(0).atMost(255)))
                .seed(0x5eedL)
                .check(xs -> assertTrue(xs.size() < 2 || xs.get(1) < 10)));
    assertThat(counterexample(said)).isEqualTo("xs = [_, 10]");
  }

  /** Two numbers, made a record. */
  record Pair(int left, int right) {}

  @Test
  void aRecordsComponentThatDidntMatterIsLeftOut() {
    var said =
        report(() ->
            forAll(lists(domain(integers(), integers().atLeast(0), Pair::new)))
                .seed(0x5eedL)
                .check(pairs -> assertTrue(pairs.isEmpty() || pairs.get(0).right() < 6)));
    assertThat(counterexample(said)).isEqualTo("pairs = [new Pair(_, 6)]");
    assertThat(said).contains("// Pair(left, right)");
    assertThat(pin(said)).isEqualTo("pin it: .example(List.of(new Pair(0, 6)))");
  }

  /** Either element may be anything, but not both: one of them has to be 0. */
  @Test
  void partsThatOnlyDontMatterOneAtATimeAreKept() {
    var said =
        report(() ->
            forAll(lists(integers().atLeast(0).atMost(255)))
                .seed(0x5eedL)
                .check(xs -> assertTrue(xs.size() != 2 || (xs.get(0) != 0 && xs.get(1) != 0))));
    assertThat(counterexample(said)).isEqualTo("xs = [0, 0]");
  }

  @Test
  void aSetsElementsAreNotLeftOut() {
    var said =
        report(() ->
            forAll(sets(integers().atLeast(0).atMost(255)))
                .seed(0x5eedL)
                .check((Set<Integer> xs) -> assertTrue(xs.size() < 2)));
    assertThat(counterexample(said)).doesNotContain("_");
  }

  /** A value of 9 or more fails, so 20 fresh values, few of them under 9, would leave it out. */
  @Test
  void aPartIsTriedAtItsSimplestFirst() {
    var said =
        report(() ->
            forAll(lists(integers().atLeast(0).atMost(1_000_000)).ofSize(1))
                .seed(0x5eedL)
                .check(xs -> assertTrue(xs.get(0) < 9)));
    assertThat(counterexample(said)).isEqualTo("xs = [9]");
  }

  /** A part with a relation-like value is still a part: relations are only between draws. */
  @Test
  void aDrawWithPartsLeftOutIsNotRelated() {
    var said =
        report(() ->
            forAll(lists(integers().atLeast(0).atMost(9)), lists(integers().atLeast(0).atMost(9)))
                .seed(0x5eedL)
                .check((xs, ys) -> assertTrue(xs.size() < 2 || !xs.equals(ys))));
    assertThat(counterexample(said)).doesNotContain("ys = xs");
  }
}
