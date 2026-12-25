package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Events;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Files;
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

  /** The counterexample of `report`, after its key, or on the line below it when stacked. */
  private static String counterexample(String report) {
    var lines = report.lines().toList();
    for (int at = 0; at < lines.size(); at++) {
      var line = lines.get(at);
      if (line.endsWith("counterexample:")) {
        return lines.get(at + 1).strip();
      }
      if (line.contains("counterexample: ")) {
        return line.substring(line.indexOf("counterexample: ") + 16);
      }
    }
    throw new AssertionError("no counterexample in " + report);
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
    forAll(integers(), integers())
        .seed(0x5eedL)
        .check((first, second) -> assertTrue(!first.equals(second)));
  }

  @Test
  void anEqualDrawIsSaidByTheEarlier() {
    var said = report(PartsAndRelationsTest::equal);
    assertThat(counterexample(said)).isEqualTo("first = 0, second = first");
    assertThat(pin(said)).isEqualTo("pin it: .example(/* first */ 0, /* second */ 0)");
    var plain = off(PartsAndRelationsTest::equal);
    assertThat(counterexample(plain)).isEqualTo("first = 0, second = 0");
    assertThat(pin(plain)).isEqualTo(pin(said));
  }

  @Test
  void aDrawOneMoreOneLessOrNegatedIsSaidByTheEarlier() {
    var next =
        report(() ->
            forAll(integers(), integers())
                .seed(0x5eedL)
                .check((first, second) -> assertTrue(second != first + 1)));
    // decision 193 sets only the lower draw to its simplest, so stops at -1 and 0; decision 203
    // lowers one as it raises the other
    assertThat(counterexample(next)).isEqualTo("first = 0, second = first + 1");
    var previous =
        report(() ->
            forAll(integers(), integers())
                .seed(0x5eedL)
                .check((first, second) -> assertTrue(second != first - 1)));
    // here `second = 0`, at its simplest, leaving `first = 1`
    assertThat(counterexample(previous)).isEqualTo("first = 1, second = first - 1");
    var negated =
        report(() ->
            forAll(integers().atLeast(-5).atMost(5), integers().atLeast(-5).atMost(5))
                .seed(0x5eedL)
                .check((first, second) -> assertTrue(first == 0 || second != -first)));
    assertThat(counterexample(negated)).isEqualTo("first = 1, second = -first");
  }

  /** `first = 3, second = first` would read as failing for any `first`, which it doesn't. */
  @Test
  void aRelationThatHoldsOnlyForSomeValuesIsNotSaid() {
    var said =
        report(() ->
            forAll(integers().atLeast(0).atMost(5), integers().atLeast(0).atMost(5))
                .seed(0x5eedL)
                .check((first, second) -> assertTrue(!first.equals(second) || first < 3)));
    assertThat(counterexample(said)).isEqualTo("first = 3, second = 3");
  }

  /** The draws, of two types, of a property that fails when they're equal as numbers. */
  private static void intAndLong() {
    forAll(integers(), longs())
        .seed(0x5eedL)
        .check((first, second) -> assertTrue(first.longValue() != second));
  }

  @Test
  void drawsOfOtherTypesAreNotRelated() {
    assertThat(counterexample(report(PartsAndRelationsTest::intAndLong)))
        .isEqualTo("first = 0, second = 0");
  }

  private static final Property2.Check<Integer, Integer> UNEQUAL =
      new Property2.Check<>() {
        @Override
        public void check(Integer first, Integer second) {
          assertTrue(!first.equals(second));
        }
      };

  /** An anonymous class's parameters have no names proptastic can read. */
  @Test
  void drawsWithoutNamesAreNotRelated() {
    var unnamed = report(() -> forAll(integers(), integers()).seed(0x5eedL).check(UNEQUAL));
    assertThat(counterexample(unnamed)).isEqualTo("0, 0");
    var oneNamed =
        report(() -> forAll(integers().named("first"), integers()).seed(0x5eedL).check(UNEQUAL));
    assertThat(counterexample(oneNamed)).isEqualTo("first = 0, 0");
    var bothNamed =
        report(() ->
            forAll(integers().named("first"), integers().named("second"))
                .seed(0x5eedL)
                .check(UNEQUAL));
    assertThat(counterexample(bothNamed)).isEqualTo("first = 0, second = first");
  }

  @Test
  void textIsRelatedOnlyWhenEqual() {
    var said =
        report(() ->
            forAll(strings(), strings())
                .seed(0x5eedL)
                .check((first, second) -> assertTrue(!first.equals(second))));
    assertThat(counterexample(said)).isEqualTo("first = \"\", second = first");
  }

  @Test
  void aDrawIsSaidByTheFirstEarlierOneItFollows() {
    var said =
        report(() ->
            forAll(integers(), integers(), integers())
                .seed(0x5eedL)
                .check((first, second, third) -> assertTrue(third != first + 1)));
    assertThat(counterexample(said)).isEqualTo("first = 0, second = 0, third = first + 1");
  }

  @Test
  void aDrawThatDidntMatterIsNotRelated() {
    var said =
        report(() ->
            forAll(integers(), integers(), integers())
                .seed(0x5eedL)
                .check((first, second, third) -> assertTrue(first != 0)));
    assertThat(counterexample(said)).isEqualTo("first = 0, second = 0, third = 0");
    assertThat(said).contains("fails for any: second, third\n");
  }

  /** A bit, 0 or 1. */
  private static Domain<Integer> bits() {
    return integers().atLeast(0).atMost(1);
  }

  /**
   * At most four relations are checked: `second = first` holds, `third` against `first` and
   * `second` and `fourth` against `first` don't, and the check stops there, so `fourth = third` is
   * never asked.
   */
  @Test
  void atMostFourRelationsAreChecked() {
    var said =
        report(() ->
            forAll(bits(), bits(), bits(), bits(), bits(), bits())
                .seed(0x5eedL)
                .check((first, second, third, fourth, fifth, sixth) ->
                    assertFalse(
                        first.equals(second) && third.equals(fourth) && fifth.equals(sixth))));
    assertThat(counterexample(said))
        .isEqualTo("first = 0, second = first, third = 0, fourth = 0, fifth = 0, sixth = 0");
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
    assertThat(counterexample(off(PartsAndRelationsTest::thirdIsZero))).isEqualTo("xs = [0, 0, 0]");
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
    assertThat(counterexample(said)).isEqualTo("pairs = [new Pair(_, 6)]  // Pair(left, right)");
    assertThat(pin(said)).isEqualTo("pin it: .example(List.of(new Pair(0, 6)))");
  }

  /** A version, `1.0`, made from two numbers that it shows as one item. */
  private static Domain<String> versions() {
    return domain(
        integers().atLeast(0).atMost(5),
        integers().atLeast(0).atMost(5),
        (major, minor) -> major + "." + minor);
  }

  /** Only the minor didn't matter, but `[_]` would say that `["0.0"]` fails too (decision 217). */
  @Test
  void anItemMadeFromAPartThatMatteredIsKept() {
    var said =
        report(() ->
            forAll(lists(versions()))
                .seed(0x5eedL)
                .check(all -> assertTrue(all.stream().allMatch(each -> each.startsWith("0")))));
    assertThat(counterexample(said)).isEqualTo("all = [\"1.0\"]");
  }

  /** The same, the two numbers added up in one component of a record. */
  @Test
  void aComponentMadeFromTwoPartsIsKept() {
    var sums = domain(bits(), bits(), bits(), (one, two, right) -> new Pair(one + two, right));
    var said =
        report(() ->
            forAll(lists(sums))
                .seed(0x5eedL)
                .check(pairs -> assertTrue(pairs.isEmpty() || pairs.get(0).left() < 1)));
    assertThat(counterexample(said)).isEqualTo("pairs = [new Pair(1, _)]  // Pair(left, right)");
  }

  /** Any version at all fails, so the item is left out whole. */
  @Test
  void anItemMadeFromPartsThatAllDidntMatterIsLeftOut() {
    var said =
        report(() ->
            forAll(lists(versions()), integers())
                .seed(0x5eedL)
                .check((all, other) -> assertTrue(all.isEmpty())));
    assertThat(counterexample(said)).startsWith("all = [_]");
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

  /** `ys = xs` would hold, but `xs` has a part left out, so it is said as it is. */
  @Test
  void aDrawWithPartsLeftOutIsNotRelated() {
    var said =
        report(() ->
            forAll(lists(bits()).ofSize(2), lists(bits()).ofSize(2))
                .seed(0x5eedL)
                .check((xs, ys) -> assertTrue(!xs.get(0).equals(ys.get(0)))));
    assertThat(counterexample(said)).isEqualTo("xs = [0, _], ys = [0, _]");
  }

  /** What an event of `property`'s failure, run by the test `test`, says. */
  private String event(Runnable property, String test) throws java.io.IOException {
    System.setProperty(Events.SETTING, "true");
    report(property);
    return Files.readString(Events.file(dir, PartsAndRelationsTest.class.getName() + "#" + test));
  }

  @Test
  void anEventKeepsEveryValueWhereTheCounterexampleLeavesItOut() throws java.io.IOException {
    var parts =
        event(
            PartsAndRelationsTest::thirdIsZero,
            "anEventKeepsEveryValueWhereTheCounterexampleLeavesItOut()");
    assertThat(parts)
        .contains(
            "\"counterexample\":{\"text\":\"xs = [_, _, 0]\","
                + "\"values\":[{\"name\":\"xs\",\"text\":\"[0, 0, 0]\"}]}");
    var related =
        event(
            PartsAndRelationsTest::equal,
            "anEventKeepsEveryValueWhereTheCounterexampleLeavesItOut()");
    assertThat(related)
        .contains(
            "\"counterexample\":{\"text\":\"first = 0, second = first\","
                + "\"values\":[{\"name\":\"first\",\"text\":\"0\"},{\"name\":\"second\",\"text\":\"0\"}]}");
  }

  /** `second == first + 1`, found where lowering one draw at a time can't go on. */
  private static void adjacent() {
    forAll(integers(), integers())
        .seed(0x5eedL)
        .check((first, second) -> assertTrue(second != first + 1));
  }

  /** Bringing draws together is shrinking, not a redraw, so `PROPTASTIC_REDRAWS=0` keeps it. */
  @Test
  void drawsAreBroughtTogetherWithRedrawsOff() {
    assertThat(counterexample(off(PartsAndRelationsTest::adjacent)))
        .isEqualTo("first = 0, second = 1");
    assertThat(counterexample(report(PartsAndRelationsTest::adjacent)))
        .isEqualTo("first = 0, second = first + 1");
  }

  /** A try an assumption rejects isn't counted, so an element drawn odd doesn't keep it. */
  @Test
  void aTryAnAssumptionRejectsIsNotCounted() {
    var said =
        report(() ->
            forAll(lists(integers().atLeast(0).atMost(255)))
                .seed(0x5eedL)
                .check(xs -> {
                  assume(xs.isEmpty() || xs.get(0) % 2 == 0);
                  assertTrue(xs.size() < 3 || xs.get(2) != 0);
                }));
    assertThat(counterexample(said)).isEqualTo("xs = [_, _, 0]");
  }

  /** Stacked, the counterexample is four spaces in, so breaks where it's wider than that leaves. */
  @Test
  void aStackedCounterexampleBreaksFourSpacesIn() {
    var wide = "a".repeat(44);
    var said =
        report(() ->
            forAll(lists(elements(wide)).ofSize(2))
                .seed(0x5eedL)
                .check(xs -> assertTrue(xs.size() < 2)));
    // `xs = [...]` is 101 wide, past the 96 left of 100 four spaces in
    assertThat(said)
        .contains(
            "  shrunk counterexample:\n    xs = [\n        \""
                + wide
                + "\",\n        \""
                + wide
                + "\"]\n");
  }
}
