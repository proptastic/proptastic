package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.Events;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code checkOrdering} and {@code checkEquals} (decisions 150, 151 and 172). */
class LawsTest {
  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  /** How {@code property} fails {@code comparator}'s laws, from the seed the docs use. */
  private static <T> PropertyFailure ordering(
      Property1<T> property, Comparator<? super T> comparator) {
    return assertThrows(
        PropertyFailure.class, () -> property.seed(0x5eedL).checkOrdering(comparator));
  }

  /** How {@code property} fails equality's laws, from the seed the docs use. */
  private static PropertyFailure equality(Property1<?> property) {
    return assertThrows(PropertyFailure.class, () -> property.seed(0x5eedL).checkEquals());
  }

  /** What {@code running} printed on stderr. */
  private static String stderr(Runnable running) {
    var was = System.err;
    var out = new ByteArrayOutputStream();
    System.setErr(new PrintStream(out, true, StandardCharsets.UTF_8));
    try {
      running.run();
    } finally {
      System.setErr(was);
    }
    return out.toString(StandardCharsets.UTF_8);
  }

  @Test
  void aPassingLawWritesItsPassEvent(@TempDir Path dir) throws IOException {
    var was = System.getProperty(Settings.DIR);
    System.setProperty(Settings.DIR, dir.toString());
    // a gate can switch events off around the run; this test reads one
    System.setProperty(Events.SETTING, "true");
    try {
      forAll(integers()).tries(5).checkOrdering(Comparator.naturalOrder());
      assertThat(passEvent(dir)).contains("\"reason\":\"property-passed\"");
      forAll(integers()).tries(5).checkEquals();
      assertThat(passEvent(dir)).contains("\"reason\":\"property-passed\"");
    } finally {
      System.clearProperty(Events.SETTING);
      if (was == null) {
        System.clearProperty(Settings.DIR);
      } else {
        System.setProperty(Settings.DIR, was);
      }
    }
  }

  /**
   * The one event under {@code dir}, taken away so the next run writes its own: found by listing,
   * as the file's name is the test's id, which mutastic's renamed copy of this class changes.
   */
  private static String passEvent(Path dir) throws IOException {
    var file = Events.file(dir, "any").getParent();
    try (var files = Files.list(file)) {
      var only = files.filter(path -> path.toString().endsWith(".json")).toList();
      assertThat(only).hasSize(1);
      var text = Files.readString(only.get(0));
      Files.delete(only.get(0));
      return text;
    }
  }

  @Test
  void aThreeValueExampleIsForTheLawsAndALawsExampleIsThreeValues() {
    var three = forAll(integers()).example(1, 2, 3);
    assertThatThrownBy(() -> three.check(number -> {}))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage(
            "an example of three values, .example(a, b, c), is for checkEquals() and"
                + " checkOrdering(…): .check(…) draws one, pinned as .example(a)");
    var one = forAll(integers()).example(1);
    assertThatThrownBy(one::checkEquals)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("checkEquals() draws three values, a, b and c: pin them as .example(a, b, c)");
    var listed = forAll(integers()).examples(List.of(1, 2, 3));
    assertThatThrownBy(() -> listed.checkOrdering(Comparator.naturalOrder()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage(
            "checkOrdering(…) draws three values, a, b and c: pin them as .example(a, b, c)");
  }

  @Test
  void theLawsTakeTheChainsSettingsAndTheDomainsFilter() {
    var printed =
        stderr(
            () ->
                forAll(integers().filter(number -> number % 2 == 0))
                    .tries(7)
                    .example(2, 2, 4)
                    .checkOrdering(
                        (one, other) -> {
                          assertThat(one % 2).isZero();
                          assertThat(other % 2).isZero();
                          return Integer.compare(one, other);
                        }));
    assertThat(printed).isEmpty();
  }

  @Test
  void aTotalOrderPasses() {
    forAll(integers()).seed(0x5eedL).checkOrdering(Comparator.naturalOrder());
    forAll(strings()).seed(0x5eedL).checkOrdering(Comparator.naturalOrder());
    forAll(doubles()).seed(0x5eedL).checkOrdering(Double::compare);
  }

  @Test
  void aComparatorThatIgnoresNaNFailsAntisymmetricOrTransitive() {
    Comparator<Double> naive = (one, other) -> one < other ? -1 : one > other ? 1 : 0;
    var failed = ordering(forAll(doubles()).tries(1_000), naive);
    assertThat(failed.getMessage()).containsAnyOf("transitive:", "antisymmetric:");
    assertThat(failed.input()).contains("NaN").contains("a = ").contains("b = ").contains("c = ");
  }

  @Test
  void eachOrderLawIsNamed() {
    Comparator<Integer> after = (one, other) -> one.equals(other) ? 1 : Integer.compare(one, other);
    assertThat(ordering(forAll(integers()), after).getMessage()).contains("reflexive:");
    Comparator<Integer> lopsided = (one, other) -> one.equals(other) ? 0 : one < other ? -1 : 0;
    assertThat(ordering(forAll(integers()), lopsided).getMessage()).contains("antisymmetric:");
    // level with all but a neighbour: close values tie, so 0 ~ 1 ~ 2 but 0 < 2
    Comparator<Integer> near =
        (one, other) -> Math.abs((long) one - other) <= 1 ? 0 : Integer.compare(one, other);
    assertThat(ordering(forAll(integers().atLeast(0).atMost(3)), near).getMessage())
        .contains("transitive:");
  }

  /**
   * Values a step apart tie, so 1 ~ 2 and 2 ~ 3 but 1 < 3: found over every {@code int}, not a
   * range picked to make it likely. {@code Comparator}'s contract asks that values comparing as 0
   * compare the same way with any third, which is transitivity's level case.
   */
  @Test
  void anOrderThatTiesNeighboursBreaksTransitivity() {
    Comparator<Integer> tiesNeighbours =
        (one, other) -> Math.abs((long) one - other) <= 1 ? 0 : Integer.compare(one, other);
    assertThat(ordering(forAll(integers()).tries(1_000), tiesNeighbours).getMessage())
        .startsWith("transitive: compare(a, b) is 0, but compare(a, c) is ");
  }

  @Test
  void anOrderInconsistentWithEqualsOnlyWarnsOnce() {
    var scales = elements(new BigDecimal("1.0"), new BigDecimal("1.00"));
    var printed = stderr(() -> forAll(scales).seed(0x5eedL).checkOrdering(BigDecimal::compareTo));
    assertThat(printed).contains("! consistent with equals: compare(");
    assertThat(printed.lines().filter(line -> line.startsWith("! consistent"))).hasSize(1);
  }

  /** How a law's draw drew, by its two flags: again, near, or on its own. */
  private enum Way {
    AGAIN,
    NEAR,
    OWN
  }

  private static Way way(TypedChoices drawn) {
    return drawn.value(0) == 1 ? Way.AGAIN : drawn.value(1) == 1 ? Way.NEAR : Way.OWN;
  }

  @Test
  void bAndCAreDrawnAgainOneTryInFourAndNearOneInFour() {
    var drawA = new Again<>(lists(strings().from(LETTERS)), null);
    var drawB = new Again<>(lists(strings().from(LETTERS)), drawA);
    var drawC = new Again<>(lists(strings().from(LETTERS)), drawB);
    var random = new SplittableRandom(9);
    var ways = new java.util.EnumMap<Way, Integer>(Way.class);
    int tries = 4_000;
    for (int at = 0; at < tries; at++) {
      var source = new Source(Choices.random(random.split()));
      var first = source.draw(drawA);
      int mark = source.mark();
      var second = source.draw(drawB);
      var wayB = way(source.since(mark));
      mark = source.mark();
      var third = source.draw(drawC);
      var wayC = way(source.since(mark));
      ways.merge(wayB, 1, Integer::sum);
      ways.merge(wayC, 1, Integer::sum);
      // a copy is a separate value, equal to the one before even when that one was drawn near
      if (wayB == Way.AGAIN) {
        assertThat(second).isEqualTo(first).isNotSameAs(first);
      }
      if (wayC == Way.AGAIN) {
        assertThat(third).isEqualTo(second).isNotSameAs(second);
      }
    }
    assertThat(ways.get(Way.AGAIN) / (2.0 * tries)).isCloseTo(0.25, within(0.02));
    assertThat(ways.get(Way.NEAR) / (2.0 * tries)).isCloseTo(0.25, within(0.02));
  }

  /** Each value a law's draws draw from {@code domain} over {@code tries} random tries. */
  private static <T> List<List<T>> drawn(Domain<T> domain, int tries) {
    var drawA = new Again<>(domain, null);
    var drawB = new Again<>(domain, drawA);
    var drawC = new Again<>(domain, drawB);
    var random = new SplittableRandom(17);
    var out = new java.util.ArrayList<List<T>>();
    for (int at = 0; at < tries; at++) {
      var choices = Choices.random(random.split());
      var source = new Source(choices);
      var values = List.of(source.draw(drawA), source.draw(drawB), source.draw(drawC));
      // the try's choices draw the same three again
      var again = new Source(Choices.replay(choices.drawn()));
      assertThat(List.of(again.draw(drawA), again.draw(drawB), again.draw(drawC)))
          .isEqualTo(values);
      out.add(values);
    }
    return out;
  }

  @Test
  void aNearFloatStaysInBoundsAndReplays() {
    var tries = drawn(floats().atLeast(0).atMost(1), 2_000);
    assertThat(tries)
        .allSatisfy(values -> assertThat(values).allMatch(value -> value >= 0 && value <= 1));
    // and some are a hair apart: the next float, or a small power of two away
    assertThat(tries)
        .anyMatch(
            values ->
                !values.get(0).equals(values.get(1))
                    && Math.abs(values.get(0) - values.get(1)) <= Math.ulp(values.get(0)));
  }

  @Test
  void aNearStringSwapsOneLettersCase() {
    var letters = strings().from(LETTERS);
    assertThat(letters.neighbour("ab", 0)).isEqualTo("Ab");
    assertThat(letters.neighbour("ab", 1)).isEqualTo("aB");
    assertThat(letters.neighbour("ab", 2)).isEqualTo("Ab");
    assertThat(letters.neighbour("a1B", 1)).isEqualTo("a1b");
    // only to a character the domain draws, so a near value is one it could have drawn
    assertThat(strings().from(LOWERCASE).neighbour("ab", 0)).isNull();
    assertThat(strings().from(LOWERCASE, "B").neighbour("ab", 0)).isEqualTo("aB");
    assertThat(letters.neighbour("", 0)).isNull();
    // only Lu and Ll, by Unicode 16.0's simple mapping, round trip: not title case, ß, İ,
    // the long s, Kelvin, a circled letter or a Roman numeral
    for (var none :
        List.of("1-2", "\u01C5", "\u00DF", "\u0130", "\u017F", "\u212A", "\u24B6", "\u2160")) {
      assertThat(strings().neighbour(none, 0)).as(none).isNull();
    }
    assertThat(strings().neighbour("\u00E9\uD801\uDC28", 1)).isEqualTo("\u00E9\uD801\uDC00");
  }

  @Test
  void theCaseTableSwapsLettersBothWays() {
    assertThat(CasePairs.other('a')).isEqualTo('A');
    assertThat(CasePairs.other('A')).isEqualTo('a');
    assertThat(CasePairs.other('1')).isEqualTo('1');
    assertThat(CasePairs.UNICODE).isEqualTo("16.0.0");
  }

  @Test
  void aNearDoubleIsTheNextOneOrAPowerOfTwoAway() {
    assertThat(doubles().neighbour(1.0, 0)).isEqualTo(Math.nextUp(1.0));
    assertThat(doubles().neighbour(1.0, 1)).isEqualTo(Math.nextDown(1.0));
    // (hint >>> 1) mod 3 isn't 0: 2^((hint >>> 3) mod 121 - 60) away, here 2^1
    long two = 2 | (61L << 3);
    assertThat(doubles().neighbour(1.0, two)).isEqualTo(3.0);
    assertThat(doubles().neighbour(1.0, two | 1)).isEqualTo(-1.0);
    assertThat(doubles().neighbour(1.0, 2)).isEqualTo(1.0 + 0x1p-60);
    // held to the range
    assertThat(doubles().atLeast(0).atMost(1).neighbour(1.0, 0)).isEqualTo(1.0);
    assertThat(doubles().atLeast(0).atMost(1).neighbour(0.5, two)).isEqualTo(1.0);
    assertThat(doubles().neighbour(Double.NaN, 0)).isNull();
    assertThat(doubles().neighbour(Double.POSITIVE_INFINITY, 0)).isNull();
    assertThat(floats().neighbour(1f, 0)).isEqualTo(Math.nextUp(1f));
    assertThat(floats().neighbour(1f, 1)).isEqualTo(Math.nextDown(1f));
    assertThat(floats().neighbour(1f, two | 1)).isEqualTo(-1f);
    // in float's own arithmetic: 2^-20 is a float step from 1, 2^-60 none
    assertThat(floats().neighbour(1f, 2 | (40L << 3))).isEqualTo(1f + 0x1p-20f);
    assertThat(floats().neighbour(1f, 2)).isEqualTo(1f);
    assertThat(floats().atLeast(0).atMost(1).neighbour(1f, 0)).isEqualTo(1f);
    assertThat(floats().neighbour(Float.NaN, 0)).isNull();
  }

  /** {@code domain}'s value from some random choices, then drawn again with a hint of 0. */
  private static <T> List<T> plainAndNear(Domain<T> domain) {
    var choices = Choices.random(new SplittableRandom(3));
    new Source(choices).draw(domain);
    var drawn = new Source.Drawn(choices.drawn(), Source.Drawn.NO_HINTS);
    var near = Source.replaying(drawn.hinted(0));
    var value = near.draw(domain);
    assertThat(near.tookEveryHint()).isTrue();
    return List.of(Source.replaying(drawn).draw(domain), value);
  }

  /** {@code text} with its first letter's case swapped. */
  private static String swapped(String text) {
    char first = text.charAt(0);
    char other =
        Character.isUpperCase(first) ? Character.toLowerCase(first) : Character.toUpperCase(first);
    return other + text.substring(1);
  }

  record Email(String text) {}

  record Pair(int number, String text) {}

  @Test
  void aDomainMadeFromOthersPassesTheHintToItsLeaves() {
    var text = strings().from(LETTERS).ofLength(3);
    var mapped = plainAndNear(text.map(Email::new));
    assertThat(mapped.get(1).text()).isEqualTo(swapped(mapped.get(0).text()));
    var pairs = plainAndNear(domain(integers(), text, Pair::new));
    assertThat(pairs.get(1))
        .isEqualTo(new Pair(pairs.get(0).number(), swapped(pairs.get(0).text())));
    var flat =
        plainAndNear(
            integers()
                .atLeast(1)
                .atMost(3)
                .flatMap(length -> strings().from(LETTERS).ofLength(length)));
    assertThat(flat.get(1)).isEqualTo(swapped(flat.get(0)));
    var either = plainAndNear(oneOf(text, strings().from(LETTERS).ofLength(5)));
    assertThat(either.get(1)).isEqualTo(swapped(either.get(0)));
    var filtered = plainAndNear(text.filter(word -> !word.isEmpty()));
    assertThat(filtered.get(1)).isEqualTo(swapped(filtered.get(0)));
    // no leaf with a neighbour takes no hint, so the draw falls back to moving a choice
    var choices = Choices.random(new SplittableRandom(3));
    new Source(choices).draw(integers());
    var unhinted = Source.replaying(new Source.Drawn(choices.drawn(), new long[] {0}));
    unhinted.draw(integers());
    assertThat(unhinted.tookEveryHint()).isFalse();
  }

  /** {@code values} under {@code bounds} nudged by the choices {@code index}, {@code up}, k. */
  private static long[] nudged(long[] values, long[] bounds, long... choices) {
    var from = new Source.Drawn(TypedChoices.of(values, bounds), Source.Drawn.NO_HINTS);
    var source = new Source(Choices.replay(TypedChoices.untyped(choices)));
    return Again.nudged(source, from).choices().values();
  }

  @Test
  void aNudgeMovesOneChoiceByAPowerOfTwoWithinItsBound() {
    long[] hundreds = {100, 100};
    assertThat(nudged(new long[] {5, 7}, hundreds, 1, 1, 3)).containsExactly(5, 15);
    assertThat(nudged(new long[] {5, 7}, hundreds, 0, 0, 2)).containsExactly(1, 7);
    // held to 0 and to the bound
    assertThat(nudged(new long[] {3}, new long[] {100}, 0, 0, 2)).containsExactly(0);
    assertThat(nudged(new long[] {0}, new long[] {100}, 0, 0, 0)).containsExactly(0);
    assertThat(nudged(new long[] {98}, new long[] {100}, 0, 1, 2)).containsExactly(100);
    assertThat(nudged(new long[] {100}, new long[] {100}, 0, 1, 0)).containsExactly(100);
    // k no wider than the bound: 100 is 7 bits, so 2^6 at most
    assertThat(nudged(new long[] {5}, new long[] {100}, 0, 1, 60)).containsExactly(69);
    assertThat(nudged(new long[] {0}, new long[] {0}, 0, 1, 5)).containsExactly(0);
    // unsigned: a choice past Long.MAX_VALUE, and 2^62 the widest step
    assertThat(nudged(new long[] {-2}, new long[] {-1}, 0, 1, 2)).containsExactly(-1);
    assertThat(nudged(new long[] {-1}, new long[] {-1}, 0, 0, 63)).containsExactly(-1 - (1L << 62));
    assertThat(nudged(new long[] {0}, new long[] {-1}, 0, 1, 63)).containsExactly(1L << 62);
    // no choices: nothing moves, and nothing more is drawn
    var none = new Source.Drawn(TypedChoices.empty(), Source.Drawn.NO_HINTS);
    var source = new Source(Choices.replay(TypedChoices.untyped(1, 1, 1)));
    assertThat(Again.nudged(source, none)).isSameAs(none);
    assertThat(source.mark()).isZero();
  }

  /** {@code b}, drawn from {@code choices} after {@code a} took its own, the first of them. */
  private static <T> T second(Domain<T> domain, long... choices) {
    var drawA = new Again<>(domain, null);
    var drawB = new Again<>(domain, drawA);
    var source = new Source(Choices.replay(TypedChoices.untyped(choices)));
    source.draw(drawA);
    return source.draw(drawB);
  }

  @Test
  void eachWayOfDrawingBTakesItsOwnChoices() {
    var pairs = strings().from(LETTERS).ofLength(2);
    // "ab", then: again; on its own, "cd"; near, the hint asking the domain; near, nudged
    assertThat(second(pairs, 0, 1, 1)).isEqualTo("ab");
    assertThat(second(pairs, 0, 1, 0, 0, 2, 3)).isEqualTo("cd");
    assertThat(second(pairs, 0, 1, 0, 1, 1)).isEqualTo("aB");
    assertThat(second(pairs, 0, 1, 0, 1, 1L << 61, 0, 1, 0)).isEqualTo("bb");
    // a domain with no neighbour takes no hint, so its value is nudged
    assertThat(second(elements("x", "y", "z"), 0, 0, 1, 0, 0, 1, 0)).isEqualTo("y");
  }

  @Test
  void lettersHaveOnlyTheCharactersTheyDraw() {
    var oneLine = Letters.of(null, StringDomain.LINE_BREAKS, false);
    assertThat(oneLine.has('a')).isTrue();
    assertThat(oneLine.has('\n')).isFalse();
    assertThat(Letters.of("ab".codePoints().toArray(), new int[0], false).has('c')).isFalse();
    assertThat(strings().neighbour("A", 0)).isEqualTo("a");
  }

  /** An address equal to another by its letters, any case, but hashed as written. */
  record CaseBlind(String text) {
    @Override
    public boolean equals(Object other) {
      return other instanceof CaseBlind that && that.text.equalsIgnoreCase(text);
    }

    @Override
    public int hashCode() {
      return text.hashCode();
    }
  }

  private static final Domain<CaseBlind> ADDRESSES =
      strings().from(LETTERS, DIGITS, "@.").map(CaseBlind::new);

  /**
   * The near draw's headline find: an {@code equals} that ignores case with a {@code hashCode} that
   * doesn't, over an address's characters, where the copy alone took a median of 2,137 tries.
   * Measured over 500 seeds, the near draw found it within 100 on every one (median 4, p90 12); 9
   * of 10 leaves room for the draws a test's own name keys.
   */
  @Test
  void anEqualsThatIgnoresCaseIsFoundWithin100Tries() {
    int found = 0;
    for (long seed = 1; seed <= 10; seed++) {
      try {
        forAll(ADDRESSES).seed(seed).tries(100).checkEquals();
      } catch (PropertyFailure failure) {
        assertThat(failure.getMessage()).contains("hash:");
        found++;
      }
    }
    assertThat(found).isGreaterThanOrEqualTo(9);
  }

  @Test
  void anEqualsThatIgnoresCaseShrinksToOneLetterBothWays() {
    var failed = equality(forAll(ADDRESSES));
    assertThat(failed.input())
        // the record shows by its class's name, which mutastic's copy of this class changes
        .containsPattern("a = new [\\w.]*CaseBlind\\(\"a\"\\)")
        .containsPattern("b = new [\\w.]*CaseBlind\\(\"A\"\\)");
    // and a seed draws the same failure again
    var again = equality(forAll(ADDRESSES));
    assertThat(again.input()).isEqualTo(failed.input());
    assertThat(again.getMessage()).isEqualTo(failed.getMessage());
  }

  @Test
  void anExampleIsTheThreeValues() {
    var failed =
        equality(forAll(integers().map(Near::new)).example(new Near(0), new Near(1), new Near(2)));
    assertThat(failed.input()).contains("a = ", "b = ", "c = ");
    assertThat(failed.getMessage()).contains("transitive:");
  }

  /** The failure's message on the one example {@code a}, {@code b}, {@code c}. */
  private static <T> String broken(Comparator<T> order, T a, T b, T c) {
    var example = forAll(integers().map(number -> a)).example(a, b, c).tries(0);
    return assertThrows(PropertyFailure.class, () -> example.checkOrdering(order)).getMessage();
  }

  /** Rock, paper, scissors on 0, 1 and 2: each beats the next, so no order. */
  private static final Comparator<Integer> CYCLE =
      (one, other) -> one.equals(other) ? 0 : Math.floorMod(other - one, 3) == 1 ? -1 : 1;

  @Test
  void eachOrderLawSaysWhatBrokeIt() {
    Comparator<Integer> after = (one, other) -> one.equals(other) ? 1 : Integer.compare(one, other);
    assertThat(broken(after, 1, 2, 3)).contains("reflexive: compare(a, a) is 1, not 0");
    Comparator<Integer> lopsided = (one, other) -> one.equals(other) ? 0 : one < other ? -1 : 0;
    assertThat(broken(lopsided, 1, 2, 3))
        .contains("antisymmetric: compare(a, b) is -1 and compare(b, a) is 0");
    assertThat(broken(lopsided, 2, 2, 3))
        .contains("antisymmetric: compare(b, c) is -1 and compare(c, b) is 0");
    assertThat(broken(CYCLE, 0, 1, 2))
        .contains(
            "transitive: compare(a, b) is negative and compare(b, c) is negative, but compare(a,"
                + " c) is positive");
    assertThat(broken(CYCLE, 2, 1, 0))
        .contains(
            "transitive: compare(a, b) is positive and compare(b, c) is positive, but compare(a,"
                + " c) is negative");
    Comparator<Integer> near =
        (one, other) -> Math.abs(one - other) <= 1 ? 0 : Integer.compare(one, other);
    assertThat(broken(near, 0, 1, 2))
        .contains(
            "transitive: compare(a, b) is 0, but compare(a, c) is negative and compare(b, c) is 0");
    assertThat(broken(near, 2, 1, 0))
        .contains(
            "transitive: compare(a, b) is 0, but compare(a, c) is positive and compare(b, c) is 0");
  }

  @Test
  void aTotalOrderOfEachShapePasses() {
    // each way round, and level, for each pair: none fails the laws
    for (var triple :
        List.of(List.of(0, 1, 2), List.of(2, 1, 0), List.of(1, 1, 1), List.of(0, 2, 1))) {
      forAll(integers())
          .example(triple.get(0), triple.get(1), triple.get(2))
          .tries(0)
          .checkOrdering(Comparator.<Integer>naturalOrder());
    }
  }

  @Test
  void theWarningNamesThePairAndWhatASortedSetDoes() {
    var one = new BigDecimal("1.0");
    var two = new BigDecimal("1.00");
    var printed =
        stderr(
            () ->
                forAll(elements(one))
                    .example(one, two, one)
                    .tries(0)
                    .checkOrdering(BigDecimal::compareTo));
    assertThat(printed)
        .isEqualTo(
            "! consistent with equals: compare(a, b) is 0, but a.equals(b) is false, with a = 1.0"
                + " and b = 1.00: a TreeSet or TreeMap ordered so keeps only one of them"
                + System.lineSeparator());
    Comparator<Badly> byNameThenAge =
        Comparator.comparing(Badly::name).thenComparingInt(Badly::age);
    var ada = new Badly("Ada", 1);
    var older = new Badly("Ada", 2);
    var other =
        stderr(
            () ->
                forAll(elements(ada))
                    .example(ada, ada, older)
                    .tries(0)
                    .checkOrdering(byNameThenAge));
    // the record shows by its class's name, which mutastic's copy of this class changes
    assertThat(other)
        .startsWith(
            "! consistent with equals: compare(b, c) is not 0, but b.equals(c) is true, with b =")
        .contains("Badly(\"Ada\", 1) and c = ")
        .endsWith(
            "Badly(\"Ada\", 2): a TreeSet or TreeMap ordered so keeps both as different"
                + System.lineSeparator());
    assertThat(
            stderr(() -> forAll(elements(1, 2)).checkOrdering(Comparator.<Integer>naturalOrder())))
        .isEmpty();
  }

  @Test
  void aLawsDrawsShapeIsItsDomainsAndAgain() {
    var drawA = new Again<>(integers(), null);
    var drawB = new Again<>(integers(), drawA);
    assertThat(drawA.shape()).isEqualTo(integers().shape());
    assertThat(drawB.shape()).isEqualTo("again(" + integers().shape() + ")");
  }

  @Test
  void aLawsDrawsPlainChoicesAreItsDomainsAfterTwoUnsetFlags() {
    var drawA = new Again<>(integers(), null);
    var drawB = new Again<>(integers(), drawA);
    assertThat(drawA.plainChoices(5)).isEqualTo(integers().plainChoices(5));
    assertThat(drawB.plainChoices(5))
        .startsWith(0L, 0L)
        .hasSize(integers().plainChoices(5).length + 2)
        .endsWith(integers().plainChoices(5));
    var mapped = integers().map(number -> number);
    assertThat(new Again<>(mapped, null).plainChoices(5)).isNull();
    assertThat(new Again<>(mapped, new Again<>(mapped, null)).plainChoices(5)).isNull();
  }

  /** Throws on {@code null}, as an {@code equals} that casts first does. */
  record Throwing(int n) {
    @Override
    @SuppressWarnings("EqualsGetClass")
    public boolean equals(Object other) {
      return other.getClass() == Throwing.class && ((Throwing) other).n == n;
    }

    @Override
    public int hashCode() {
      return n;
    }
  }

  @Test
  void anEqualsThatThrowsOnNullBreaksTheNullLaw() {
    var failed = equality(forAll(integers().map(Throwing::new)));
    assertThat(failed.getMessage())
        .contains("null: a.equals(null) threw java.lang.NullPointerException");
    assertThat(failed.getCause()).hasCauseInstanceOf(NullPointerException.class);
  }

  /** Equal by name, hashed by name and age. */
  record Badly(String name, int age) {
    @Override
    public boolean equals(Object other) {
      return other instanceof Badly that && that.name.equals(name);
    }

    @Override
    public int hashCode() {
      return name.hashCode() * 31 + age;
    }
  }

  @Test
  void eachEqualityLawIsNamed() {
    forAll(any(Badly.class).map(badly -> badly.name())).seed(0x5eedL).checkEquals();
    var ada = integers().atLeast(0).atMost(3).map(age -> new Badly("Ada", age));
    assertThat(equality(forAll(ada)).getMessage()).contains("hash:");
    assertThat(equality(forAll(integers().map(Never::new))).getMessage()).contains("reflexive:");
    assertThat(equality(forAll(integers().map(Nullish::new))).getMessage()).contains("null:");
    assertThat(equality(forAll(integers().map(Lopsided::new))).getMessage()).contains("symmetric:");
    assertThat(equality(forAll(integers().atLeast(0).atMost(3).map(Near::new))).getMessage())
        .contains("transitive:");
  }

  /** Never equal, even to itself. */
  record Never(int n) {
    @Override
    public boolean equals(Object other) {
      return false;
    }

    @Override
    public int hashCode() {
      return n;
    }
  }

  /** Equal to null, and throws on it. */
  record Nullish(int n) {
    @Override
    @SuppressWarnings("EqualsHashCode")
    public boolean equals(Object other) {
      return other == null || (other instanceof Nullish that && that.n == n);
    }

    @Override
    public int hashCode() {
      return n;
    }
  }

  /** Equal to any lesser or equal one. */
  record Lopsided(int n) {
    @Override
    public boolean equals(Object other) {
      return other instanceof Lopsided that && that.n <= n;
    }

    @Override
    public int hashCode() {
      return 0;
    }
  }

  /** Equal to a neighbour. */
  record Near(int n) {
    @Override
    public boolean equals(Object other) {
      return other instanceof Near that && Math.abs((long) that.n - n) <= 1;
    }

    @Override
    public int hashCode() {
      return 0;
    }
  }
}
