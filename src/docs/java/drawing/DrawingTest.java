package drawing;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.Domain;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * docs/concepts/how-values-are-drawn.mdx: each share the page states, measured over many draws. The shares
 * come from the code (every choice is the largest one try in 16, among the four smallest five in
 * 16, among the 256 smallest five in 16, and anywhere five in 16), so each is checked to within a
 * point. Also what seeds-and-replay.mdx says a seed does, and what shrinking.mdx says each domain
 * shrinks toward.
 */
class DrawingTest {
  private static final int TRIES = 40_000;

  private static final double POINT = 0.01;

  private static final Pattern SHRUNK_ORDER =
      Pattern.compile("shrunk counterexample: order = (?<order>\\d+)\n");

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  // snippet: quantities
  static Domain<Integer> quantities() {
    return integers().atLeast(1).atMost(10_000);
  }

  // end snippet

  @Test
  void aBoundedNumberLeansToItsNearEndAndItsFarEnd() {
    var drawn = draws(quantities(), 0x5eedL);

    assertThat(share(drawn, quantity -> quantity == 1)).isCloseTo(0.08, within(POINT));
    assertThat(share(drawn, quantity -> quantity == 10_000)).isCloseTo(0.0625, within(POINT));
    assertThat(share(drawn, quantity -> quantity <= 4)).isCloseTo(0.29, within(POINT));
    assertThat(share(drawn, quantity -> quantity <= 256)).isCloseTo(0.65, within(POINT));
  }

  @Test
  void anUnboundedIntLeansToZeroAndBothEnds() {
    var drawn = draws(integers(), 0x5eedL);

    assertThat(share(drawn, number -> number == 0)).isCloseTo(0.07, within(POINT));
    assertThat(share(drawn, number -> Math.abs((long) number) <= 128))
        .isCloseTo(0.56, within(POINT));
    assertThat(share(drawn, number -> number == Integer.MIN_VALUE))
        .isCloseTo(0.0625, within(POINT));
    assertThat(share(drawn, number -> number == Integer.MAX_VALUE))
        .isCloseTo(0.0625, within(POINT));
  }

  @Test
  void aRangeAroundZeroLeansToBothEnds() {
    var drawn = draws(integers().atLeast(-100).atMost(100), 0x5eedL);

    assertThat(share(drawn, number -> number == -100)).isCloseTo(0.065, within(POINT));
    assertThat(share(drawn, number -> number == 100)).isCloseTo(0.065, within(POINT));
  }

  @Test
  void aChoiceAmongValuesOrKindsIsEven() {
    var symbols = draws(elements("AAPL", "MSFT", "NVDA"), 0x5eedL);
    var kinds = draws(oneOf(elements("market"), elements("limit")), 0x5eedL);
    var booleans = draws(booleans(), 0x5eedL);

    assertThat(share(symbols, "AAPL"::equals)).isCloseTo(1.0 / 3, within(POINT));
    assertThat(share(symbols, "MSFT"::equals)).isCloseTo(1.0 / 3, within(POINT));
    assertThat(share(symbols, "NVDA"::equals)).isCloseTo(1.0 / 3, within(POINT));
    assertThat(share(kinds, "limit"::equals)).isCloseTo(0.5, within(POINT));
    assertThat(share(booleans, Boolean::booleanValue)).isCloseTo(0.5, within(POINT));
  }

  @Test
  void aChoiceOfManyIsEvenToo() {
    var digits = draws(elements(IntStream.rangeClosed(1, 10).boxed().toList()), 0x5eedL);

    for (int digit = 1; digit <= 10; digit++) {
      int each = digit;
      assertThat(share(digits, drawn -> drawn == each)).isCloseTo(0.1, within(POINT));
    }
  }

  // snippet: mostly-buying
  static Domain<String> sidesMostlyBuying() {
    return elements("BUY", "BUY", "BUY", "SELL");
  }

  // end snippet

  // snippet: weighted-sides
  static Domain<String> sidesWeighted() {
    return oneOf(weighted(3, elements("BUY")), elements("SELL"));
  }

  // end snippet

  @Test
  void aWeightedPartIsDrawnInProportion() {
    var sides = draws(sidesWeighted(), 0x5eedL);
    var orders =
        draws(oneOf(weighted(9, elements("limit")), weighted(1, elements("market"))), 0x5eedL);

    assertThat(share(sides, "BUY"::equals)).isCloseTo(0.75, within(POINT));
    assertThat(share(orders, "market"::equals)).isCloseTo(0.1, within(POINT));
    assertThat(shrunk(sidesWeighted())).contains("value = \"BUY\"\n");
  }

  // snippet: century-edges
  static Domain<Integer> years() {
    var years = integers().atLeast(1).atMost(3000);
    return years.edges(1600, 1700, 1800, 1900, 2000, 2100);
  }

  // end snippet

  /** The leap-year rule with its last clause forgotten: every 400th year is a leap year too. */
  private static boolean isLeapForgetting400(int year) {
    return year % 4 == 0 && year % 100 != 0;
  }

  private static boolean isLeap(int year) {
    return year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
  }

  @Test
  void edgeValuesOfYourOwnFindWhatTheRangeMisses() {
    forAll(integers().atLeast(1).atMost(3000))
        .seed(0x5eedL)
        .check(year -> assertEquals(isLeap(year), isLeapForgetting400(year)));
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(years())
                    .seed(0x5eedL)
                    .check(year -> assertEquals(isLeap(year), isLeapForgetting400(year))));
    assertThat(failure.report()).contains("year = 400\n");

    var drawn = draws(years(), 0x5eedL);
    assertThat(share(drawn, year -> year % 100 == 0 && year >= 1600 && year <= 2100))
        .isCloseTo(0.125, within(POINT));
  }

  @Test
  void aRepeatedValueIsDrawnMoreOften() {
    var sides = draws(sidesMostlyBuying(), 0x5eedL);

    assertThat(share(sides, "BUY"::equals)).isCloseTo(0.75, within(POINT));
  }

  // snippet: near-the-break
  static Domain<Integer> quantitiesNearTheBreak() {
    return oneOf(quantities(), elements(999, 1_000, 1_001));
  }

  // end snippet

  @Test
  void oneOfAddsYourOwnEdgeValues() {
    var drawn = draws(quantitiesNearTheBreak(), 0x5eedL);

    assertThat(share(drawn, quantity -> quantity >= 999 && quantity <= 1_001))
        .isCloseTo(0.5, within(POINT));
    assertThat(shrunk(quantitiesNearTheBreak())).contains("value = 1\n");
  }

  // snippet: sequences
  static Domain<String> sequences() {
    return strings().from("ACGT").ofLength(atLeast(1), atMost(12));
  }

  // end snippet

  @Test
  void aStringFromAnAlphabetHasOnlyItsLettersEachAsOften() {
    var drawn = draws(sequences(), 0x5eedL);
    var bases = String.join("", drawn);

    assertThat(drawn).allSatisfy(sequence -> assertThat(sequence).matches("[ACGT]{1,12}"));
    for (var base : List.of("A", "C", "G", "T")) {
      assertThat(
              (double) bases.chars().filter(letter -> letter == base.charAt(0)).count()
                  / bases.length())
          .isCloseTo(0.25, within(POINT));
    }
    assertThat(shrunk(sequences())).contains("value = \"A\"\n");
    assertThat(draws(strings().from("😀é"), 0x5eedL))
        .allSatisfy(text ->
            assertThat(text.codePoints()).allMatch(point -> point == 0x1F600 || point == 'é'));
  }

  // snippet: see-the-draws
  @Test
  void quantitiesReachBothEnds() {
    forAll(quantities())
        .check(quantity -> {
          classify(quantity == 1, "the least");
          classify(quantity == 10_000, "the most");
          classify(quantity > 1 && quantity < 10_000, "between");
        });
  }

  // end snippet

  // snippet: longer-baskets
  static Domain<List<Integer>> longerBaskets() {
    return lists(integers().atLeast(1).atMost(99)).averageSize(20);
  }

  // end snippet

  @Test
  void anAverageSizeIsTheAverageDrawn() {
    var baskets = draws(longerBaskets(), 0x5eedL);
    var shortLists = draws(lists(integers()).averageSize(2), 0x5eedL);
    var atLeastFive = draws(lists(integers()).ofSize(atLeast(5)).averageSize(10), 0x5eedL);
    var names = draws(strings().from("abc").averageLength(30), 0x5eedL);

    assertThat(mean(baskets.stream().map(List::size).toList())).isCloseTo(20, within(0.5));
    assertThat(mean(shortLists.stream().map(List::size).toList())).isCloseTo(2, within(0.1));
    assertThat(mean(atLeastFive.stream().map(List::size).toList())).isCloseTo(10, within(0.3));
    assertThat(atLeastFive).allSatisfy(list -> assertThat(list).hasSizeGreaterThanOrEqualTo(5));
    // A string's longest is 100, which an average of 30 reaches about 4% of the time: cut off there
    assertThat(mean(names.stream().map(String::length).toList())).isCloseTo(29.1, within(0.3));
    assertThat(draws(lists(integers()).averageSize(0), 0x5eedL)).allMatch(List::isEmpty);
  }

  @Test
  void collectionsAreUsuallyShort() {
    var lists = draws(lists(integers()), 0x5eedL);
    var capped = draws(lists(integers()).ofSize(atLeast(1), atMost(5)), 0x5eedL);
    var strings = draws(strings(), 0x5eedL);

    assertThat(share(lists, List::isEmpty)).isCloseTo(0.125, within(POINT));
    assertThat(mean(lists.stream().map(List::size).toList())).isCloseTo(7, within(0.2));
    assertThat(share(lists, list -> list.size() > 30)).isLessThan(0.02);
    assertThat(share(capped, list -> list.size() == 5)).isCloseTo(0.59, within(POINT));
    assertThat(mean(strings.stream().map(text -> text.codePointCount(0, text.length())).toList()))
        .isCloseTo(7, within(0.2));
  }

  @Test
  void charactersLeanToTheFirstLettersAndPastThePlane() {
    var characters =
        draws(strings(), 0x5eedL).stream().flatMap(text -> text.codePoints().boxed()).toList();

    assertThat(share(characters, point -> point >= 'a' && point <= 'd'))
        .isCloseTo(0.24, within(POINT));
    assertThat(share(characters, point -> point > 0xFFFF)).isCloseTo(0.29, within(POINT));
  }

  @Test
  void anOptionalIsEmptyOneTimeInFour() {
    var drawn = draws(optionals(quantities()), 0x5eedL);

    assertThat(share(drawn, Optional::isEmpty)).isCloseTo(0.25, within(POINT));
  }

  @Test
  void anUnboundedDoubleDrawsNanAndTheInfinities() {
    var drawn = draws(doubles(), 0x5eedL);

    assertThat(share(drawn, number -> Double.isNaN(number))).isCloseTo(1.0 / 48, within(POINT));
    assertThat(share(drawn, number -> number == Double.POSITIVE_INFINITY))
        .isCloseTo(1.0 / 48, within(POINT));
    assertThat(share(drawn, number -> number == Double.NEGATIVE_INFINITY))
        .isCloseTo(1.0 / 48, within(POINT));
    assertThat(draws(doubles().finite(), 0x5eedL)).allMatch(Double::isFinite);
    assertThat(draws(doubles().atLeast(0), 0x5eedL)).allMatch(Double::isFinite);
  }

  // snippet: a-nan-bug
  static double largest(List<Double> numbers) {
    double largest = Double.NEGATIVE_INFINITY;
    for (double number : numbers) {
      if (number > largest) {
        largest = number;
      }
    }
    return largest;
  }

  // end snippet

  @Test
  void aBugOnlyNanFindsShrinksToNan() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(lists(doubles()).nonEmpty())
                    .seed(0x5eedL)
                    .check(numbers ->
                        assertEquals(
                            numbers.stream().mapToDouble(Double::doubleValue).max().orElseThrow(),
                            largest(numbers))));
    assertThat(failure.report()).contains("numbers = [NaN]").contains("List.of(Double.NaN)");
  }

  @Test
  void aFailureZeroSharesShrinksAwayFromNanAndTheInfinities() {
    var notNegative = doubles().filter(number -> !(number < 0));
    int specialFirst = 0;
    // seeds where a special comes first, NaN at 101, 111, 122 and 136 since the edges of 1.1.0
    for (long seed = 101; seed <= 140; seed++) {
      long each = seed;
      var first = new ArrayList<Double>();
      var failure =
          assertThrows(
              PropertyFailure.class,
              () ->
                  forAll(notNegative)
                      .seed(each)
                      .check(number -> {
                        if (first.isEmpty()) {
                          first.add(number);
                        }
                        throw new AssertionError("fails for " + number);
                      }));
      specialFirst += Double.isFinite(first.get(0)) ? 0 : 1;
      assertThat(failure.report()).contains("shrunk counterexample: number = 0.0\n");
    }
    assertThat(specialFirst).isPositive();
  }

  @Test
  void aDoubleIsOftenWholeOrInSixteenths() {
    var drawn = draws(doubles().atLeast(0).lessThan(1), 0x5eedL);

    assertThat(share(drawn, number -> number == 0.0)).isCloseTo(0.06, within(POINT));
    assertThat(share(drawn, number -> number * 16 == Math.rint(number * 16)))
        .isCloseTo(0.50, within(POINT));
    assertThat(share(drawn, number -> number == Math.nextDown(1.0))).isCloseTo(0.03, within(POINT));
    // none tiny but the smallest normal double, a finite edge (decision 157)
    assertThat(share(drawn, number -> number > 0 && number < 1e-9 && number != Double.MIN_NORMAL))
        .isZero();
    assertThat(share(drawn, number -> number == Double.MIN_NORMAL)).isPositive();
  }

  @Test
  void aFilterKeepsTheLeanOfWhatItPasses() {
    var mapped = draws(integers().atLeast(1).atMost(100).map(lots -> lots * 100), 0x5eedL);
    var filtered = draws(quantities().filter(quantity -> quantity % 100 == 0), 0x5eedL);

    assertThat(share(mapped, quantity -> quantity == 100)).isCloseTo(0.08, within(POINT));
    assertThat(share(mapped, quantity -> quantity == 10_000)).isCloseTo(0.07, within(POINT));
    assertThat(share(filtered, quantity -> quantity == 10_000)).isCloseTo(0.92, within(POINT));
  }

  @Test
  void aSeedDrawsTheSameValues() {
    assertEquals(draws(lists(strings()), 0x5eedL), draws(lists(strings()), 0x5eedL));
    assertNotEquals(draws(lists(strings()), 0x5eedL), draws(lists(strings()), 0xfeedL));
  }

  @Test
  void aCounterexampleShrinksToTheSimplestValue() {
    assertThat(shrunk(quantities())).contains("value = 1\n");
    assertThat(shrunk(integers())).contains("value = 0\n");
    assertThat(shrunk(doubles().atLeast(0.5).atMost(2.5))).contains("value = 1.0\n");
    assertThat(shrunk(elements("AAPL", "MSFT", "NVDA"))).contains("value = \"AAPL\"\n");
    assertThat(shrunk(booleans())).contains("value = false\n");
    assertThat(shrunk(strings().nonEmpty())).contains("value = \"a\"\n");
    assertThat(shrunk(lists(integers()).nonEmpty())).contains("value = [0]\n");
    assertThat(shrunk(optionals(integers()))).contains("value = Optional.empty()\n");
  }

  /**
   * shrinking.mdx: a sparse failure past 63, that no choice divided by 3 to 8 reaches, stops short
   * of a smaller one; one at 63 or under is reached.
   */
  @Test
  void aSparseFailureCanStopShort() {
    var orders = integers().atLeast(0).atMost(100_000);
    for (long seed = 1; seed <= 20; seed++) {
      assertThat(shrunk(orders, order -> order != 100 && order < 1_000, seed))
          .contains("order = 1000\n");
      assertThat(shrunk(orders, order -> order != 50 && order < 1_000, seed))
          .contains("order = 50\n");
    }
  }

  /**
   * how-values-are-drawn.mdx: a filter that keeps one in ten stops short, at 150 from some seeds
   * and in the millions from others, where a map, or a filter that keeps one in two, doesn't.
   */
  @Test
  void aStrictFilterCanStopShort() {
    var tens = integers().filter(order -> order % 10 == 0);
    var evens = integers().filter(order -> order % 2 == 0);
    var timesTen = integers().map(order -> order * 10);
    var stoppedAt = new ArrayList<Integer>();
    for (long seed = 1; seed <= 20; seed++) {
      stoppedAt.add(counterexample(shrunk(tens, order -> order <= 100, seed)));
      assertThat(shrunk(evens, order -> order <= 100, seed)).contains("order = 102\n");
      assertThat(shrunk(timesTen, order -> order <= 100, seed)).contains("order = 110\n");
    }
    assertThat(stoppedAt).contains(150).anyMatch(order -> order > 1_000_000);
  }

  /** The shrunk {@code order} a failure's report names. */
  private static int counterexample(String report) {
    var named = SHRUNK_ORDER.matcher(report);
    assertTrue(named.find(), report);
    return Integer.parseInt(named.group("order"));
  }

  /** What a property that holds only where {@code holds} does prints with {@code seed}. */
  private static String shrunk(Domain<Integer> domain, Predicate<Integer> holds, long seed) {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .seed(seed)
                    .allow("filter", "a strict filter is what this shrinks")
                    .check(order -> assertTrue(holds.test(order), "fails for " + order)));
    return failure.getMessage() + "\n";
  }

  /** What a property that fails for every value prints. */
  private static String shrunk(Domain<?> domain) {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .check(value -> {
                      throw new AssertionError("fails for " + value);
                    }));
    return failure.getMessage() + "\n";
  }

  /** The values {@code domain} draws in {@value #TRIES} tries from {@code seed}. */
  private static <T> List<T> draws(Domain<T> domain, long seed) {
    var drawn = new ArrayList<T>();
    forAll(domain)
        .tries(TRIES)
        .seed(seed)
        .allow("filter", "this measures what a domain draws, a strict filter's among them")
        .allow("nondeterministic", "this counts what a domain draws")
        .check(drawn::add);
    assertEquals(TRIES, drawn.size());
    return drawn;
  }

  private static <T> double share(List<T> drawn, Predicate<? super T> holds) {
    return (double) drawn.stream().filter(holds).count() / drawn.size();
  }

  private static double mean(List<Integer> sizes) {
    return sizes.stream().mapToInt(Integer::intValue).average().orElseThrow();
  }
}
