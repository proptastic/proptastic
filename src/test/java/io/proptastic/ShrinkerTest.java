package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static io.proptastic.core.TypedChoices.untyped;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Characters;
import io.proptastic.core.Choices;
import io.proptastic.core.Settings;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** The shrinker knows nothing of domains; these check what it leaves of their values. */
class ShrinkerTest {
  private static <T> T shrunk(Domain<T> domain, long seed, Predicate<T> fails) {
    var result = shrinking(domain, seed, fails);
    return new Source(Choices.replay(result.choices())).draw(domain);
  }

  /** How {@code domain}'s first failing value from {@code seed} shrinks: its choices and runs. */
  private static <T> Shrinker.Result shrinking(Domain<T> domain, long seed, Predicate<T> fails) {
    var random = new SplittableRandom(seed);
    TypedChoices start;
    while (true) {
      var source = Choices.random(random.split());
      if (fails.test(new Source(source).draw(domain))) {
        // as the runner starts: replayed, keeping each draw's span
        var spanned = Choices.spanned(source.drawn());
        new Source(spanned).draw(domain);
        start = spanned.drawn();
        break;
      }
    }
    return shrinking(domain, start, fails);
  }

  /**
   * The value {@code domain}'s first failing value from {@code seed} shrinks to, where the test
   * says what each candidate drew, passing or failing, as the runner's does.
   */
  private static <T> T shrunkSeeing(Domain<T> domain, long seed, Predicate<T> fails) {
    return shrunkSeeing(domain, requireNonNull(start(domain, seed, fails)), fails);
  }

  private static <T> T shrunkSeeing(Domain<T> domain, TypedChoices start, Predicate<T> fails) {
    var result =
        Shrinker.shrink(
            start,
            Shrinker.Test.seeing(candidate -> {
              var source = Choices.spanned(candidate);
              try {
                boolean failed = fails.test(new Source(source).draw(domain));
                return new Shrinker.Ran(source.drawn(), failed);
              } catch (Choices.Overrun | Source.Rejected rejected) {
                return new Shrinker.Ran(source.drawn(), false);
              }
            }),
            Settings.SHRINK_BUDGET);
    return new Source(Choices.replay(result.choices())).draw(domain);
  }

  /**
   * The first of 1,000 tries from {@code seed} that fails, replayed keeping each draw's span, as
   * the runner starts a shrink; null if none fails, as a filter may give up every time.
   */
  private static <T> @Nullable TypedChoices start(Domain<T> domain, long seed, Predicate<T> fails) {
    var random = new SplittableRandom(seed);
    for (int each = 0; each < 1_000; each++) {
      var source = Choices.random(random.split());
      try {
        if (fails.test(new Source(source).draw(domain))) {
          var spanned = Choices.spanned(source.drawn());
          new Source(spanned).draw(domain);
          return spanned.drawn();
        }
      } catch (Source.Rejected rejected) {
        // the filter gave up: another try
      }
    }
    return null;
  }

  /** How {@code domain}'s {@code value}, drawn by its plain path, shrinks where {@code fails}. */
  private static <T> T shrunkFrom(Domain<T> domain, T value, Predicate<T> fails) {
    var spanned = Choices.spanned(untyped(requireNonNull(domain.plainChoices(value))));
    assertEquals(value, new Source(spanned).draw(domain));
    var result = shrinking(domain, spanned.drawn(), fails);
    return new Source(Choices.replay(result.choices())).draw(domain);
  }

  /** How {@code start} shrinks, drawn by {@code domain}, where {@code fails}. */
  private static <T> Shrinker.Result shrinking(
      Domain<T> domain, TypedChoices start, Predicate<T> fails) {
    var result =
        Shrinker.shrink(
            start,
            candidate -> {
              var source = Choices.spanned(candidate);
              try {
                var value = new Source(source).draw(domain);
                return fails.test(value) ? Optional.of(source.drawn()) : Optional.empty();
              } catch (Choices.Overrun | Source.Rejected rejected) {
                // A filter that rejects the candidate's value draws past its end: not a failure.
                return Optional.empty();
              }
            },
            Settings.SHRINK_BUDGET);
    return result;
  }

  private static final Domain<List<Integer>> LISTS = lists(integers()).ofSize(atMost(50));

  /**
   * A failure that comes and goes along the number line, as a round trip that drops a leading zero
   * does (1 to 9 cents in every hundred), still shrinks to the least failing value from every seed:
   * halving between 0 and a failing value lands wherever the last pass in its path was.
   */
  @Test
  void aFailureThatComesAndGoesShrinksToTheLeastFailingValue() {
    Predicate<Integer> dropsALeadingZero = cents -> cents % 100 > 0 && cents % 100 < 10;
    for (long seed = 1; seed <= 200; seed++) {
      assertEquals(
          1,
          shrunk(integers().atLeast(0).atMost(1_000_000), seed, dropsALeadingZero),
          "seed " + seed);
    }
  }

  /**
   * A map whose one entry fails shrinks to that entry alone, from every seed: an entry is three
   * choices (its flag, key and value), so only a span of three takes one out of the middle.
   */
  @Test
  void aMapShrinksToTheOneEntryThatFails() {
    var accounts = maps(integers(), integers());
    for (long seed = 1; seed <= 100; seed++) {
      assertEquals(
          java.util.Map.of(0, 101),
          shrunk(accounts, seed, map -> map.values().stream().anyMatch(cents -> cents > 100)),
          "seed " + seed);
    }
  }

  /**
   * A filtered number shrinks to the least value that passes the filter and fails, from every seed:
   * a binary search reads each value the filter rejects as a pass, and stopped at 150, so the few
   * values just below are tried once the other passes are stuck.
   */
  @Test
  void aFilteredNumberShrinksPastTheValuesItsFilterRejects() {
    var evens = integers().filter(number -> number % 2 == 0);
    for (long seed = 1; seed <= 50; seed++) {
      assertEquals(102, shrunk(evens, seed, number -> number > 100), "seed " + seed);
    }
  }

  /**
   * A number under a filter that keeps one in ten shrinks to the least value the filter keeps that
   * fails, from every seed, alone or in a list: the values between those it keeps read as passes to
   * a binary search, which stopped at 150 or in the millions, so a search draws the filter's
   * attempt again after each candidate, one higher each time, and one run finds the least value at
   * or above it the filter keeps (decision 183).
   */
  @Test
  void aStrictlyFilteredNumberShrinksToTheLeastItKeeps() {
    var tens = integers().filter(number -> number % 10 == 0);
    for (long seed = 1; seed <= 100; seed++) {
      assertEquals(110, shrunkSeeing(tens, seed, number -> number > 100), "seed " + seed);
      assertEquals(
          List.of(110),
          shrunkSeeing(lists(tens), seed, numbers -> sum(numbers) > 100),
          "seed " + seed);
    }
  }

  /**
   * A test that says only whether a candidate failed, not what it drew when it passed, still
   * shrinks a strictly filtered number to the least it keeps: a candidate whose attempts ahead fail
   * says which the filter kept, and one that passes is taken as passing.
   */
  @Test
  void aStrictlyFilteredNumberShrinksWhereOnlyFailuresAreSeen() {
    var tens = integers().filter(number -> number % 10 == 0);
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(110, shrunk(tens, seed, number -> number > 100), "seed " + seed);
    }
  }

  /**
   * A filter that keeps fewer than one value in a hundred can still stop short: a filter draws 100
   * times before it gives up, so the attempts ahead of a candidate may hold none it keeps.
   */
  @Test
  void aFilterThatKeepsFewerThanOneInAHundredCanStopShort() {
    var thousands = integers().filter(number -> number % 1_000 == 0);
    var stopped = new ArrayList<Integer>();
    for (long seed = 1; seed <= 100; seed++) {
      var start = start(thousands, seed, number -> number > 5_000);
      if (start != null) {
        stopped.add(shrunkSeeing(thousands, start, number -> number > 5_000));
      }
    }
    assertThat(stopped).isNotEmpty().anyMatch(number -> number > 10_000);
  }

  /**
   * Every candidate a strict filter's shrink runs, from the first failing value of seed 1, where
   * the test says what a passing candidate drew and where it doesn't, and in a list: pinned, so
   * each of decision 183's candidates is held, as the contract's traces hold the other passes.
   */
  @Test
  void aStrictFiltersShrinkRunsTheseCandidates() {
    var tens = integers().filter(number -> number % 10 == 0);
    Predicate<Integer> over100 = number -> number > 100;
    var alone = requireNonNull(start(tens, 1, over100));
    Predicate<List<Integer>> over100InAList = numbers -> sum(numbers) > 100;
    var inAList = requireNonNull(start(lists(tens), 1, over100InAList));
    assertEquals(
        "251 runs, 27 steps, 219/4294967295, 3f0700bb",
        traced(tens, alone, over100, true, Settings.SHRINK_BUDGET).summary());
    assertEquals(
        "251 runs, 27 steps, 219/4294967295, 3f0700bb",
        traced(tens, alone, over100, false, Settings.SHRINK_BUDGET).summary());
    assertEquals(
        "355 runs, 51 steps, 1/1 219/4294967295 0/1, 3f525b7e",
        traced(lists(tens), inAList, over100InAList, true, Settings.SHRINK_BUDGET).summary());
    assertEquals(
        "354 runs, 51 steps, 1/1 219/4294967295 0/1, d3c1043c",
        traced(lists(tens), inAList, over100InAList, false, Settings.SHRINK_BUDGET).summary());
  }

  /**
   * Every candidate the shrinks of other filters run, from seeds 1 to 3: one that keeps one in two,
   * one that keeps one in seven, a filtered number after a plain one in a record and before one,
   * and a list of even numbers.
   */
  @Test
  void otherFiltersShrinksRunTheseCandidates() {
    var evens = integers().filter(number -> number % 2 == 0);
    var sevens = integers().filter(number -> number % 7 == 3);
    var pairs = domain(integers(), integers().filter(number -> number % 10 == 0), Pair::new);
    var filteredFirst =
        domain(integers().filter(number -> number % 10 == 0), integers(), Pair::new);
    var evenItems = lists(integers().atLeast(0).atMost(1_000).filter(number -> number % 2 == 0));
    var summaries = new ArrayList<String>();
    for (long seed = 1; seed <= 3; seed++) {
      summaries.add(pinned(evens, seed, number -> number > 100));
      summaries.add(pinned(sevens, seed, number -> number > 50));
      summaries.add(pinned(pairs, seed, pair -> pair.first() > 5 && pair.second() > 100));
      summaries.add(pinned(evenItems, seed, numbers -> sum(numbers) > 1_100));
      summaries.add(pinned(filteredFirst, seed, pair -> pair.first() > 100 && pair.second() > 5));
    }
    assertEquals(
        List.of(
            "213 runs, 29 steps, 203/4294967295, e5792787",
            "198 runs, 11 steps, 103/4294967295, bd774d1b",
            "345 runs, 85 steps, 11/4294967295 219/4294967295, ac5ac92d",
            "271 runs, 17 steps, 1/1 102/1000 1/1 1000/1000 0/1, a2df6f6d",
            "462 runs, 36 steps, 219/4294967295 11/4294967295, 4066e9e0",
            "177 runs, 19 steps, 203/4294967295, 1ed34c5a",
            "169 runs, 11 steps, 103/4294967295, 6829e57f",
            "156 runs, 8 steps, 11/4294967295 219/4294967295, 80d43c82",
            "289 runs, 11 steps, 1/1 102/1000 1/1 1000/1000 0/1, 45b74ff2",
            "330 runs, 80 steps, 219/4294967295 11/4294967295, 9a9436a3",
            "202 runs, 28 steps, 203/4294967295, 3def5361",
            "148 runs, 6 steps, 103/4294967295, 1dcfb052",
            "349 runs, 92 steps, 11/4294967295 219/4294967295, 6fa384b1",
            "259 runs, 5 steps, 1/1 102/1000 1/1 1000/1000 0/1, 9bc68c6c",
            "381 runs, 81 steps, 219/4294967295 11/4294967295, 083a4bb3"),
        summaries);
  }

  /** Two numbers. */
  private record Pair(int first, int second) {}

  /** The summary of the shrink of {@code domain}'s first failing value from {@code seed}. */
  private static <T> String pinned(Domain<T> domain, long seed, Predicate<T> fails) {
    var start = requireNonNull(start(domain, seed, fails));
    return traced(domain, start, fails, true, Settings.SHRINK_BUDGET).summary();
  }

  /**
   * A strict filter's shrink within any budget runs the first candidates of the whole shrink and no
   * more.
   */
  @Test
  void aStrictFiltersShrinkKeepsToItsBudget() {
    var tens = integers().filter(number -> number % 10 == 0);
    Predicate<List<Integer>> over100 = numbers -> sum(numbers) > 100;
    var start = requireNonNull(start(lists(tens), 1, over100));
    var whole = traced(lists(tens), start, over100, true, Settings.SHRINK_BUDGET).candidates();
    for (int budget = 0; budget <= whole.size() + 1; budget++) {
      assertEquals(
          whole.subList(0, Math.min(budget, whole.size())),
          traced(lists(tens), start, over100, true, budget).candidates(),
          "within " + budget);
    }
  }

  /**
   * A number from 3 * 2^64 - 5 up fails: its high 64 bits, 3, can't go lower alone, nor its low
   * ones, 0, so only lowering it as one number gets to 2 and 2^64 - 5, from seeds 1 to 3. Pinned,
   * as the binary search's candidates and the round after the pass that found it are what a change
   * to either would move.
   */
  @Test
  void aWideNumberJustPastAMultipleOf2To64ShrinksToItsBound() {
    var bound =
        BigInteger.TWO.pow(64).multiply(BigInteger.valueOf(3)).subtract(BigInteger.valueOf(5));
    var wide =
        bigIntegers()
            .atLeast(BigInteger.ZERO)
            .atMost(BigInteger.TWO.pow(128).subtract(BigInteger.ONE));
    Predicate<BigInteger> pastTheBound = number -> number.compareTo(bound) >= 0;
    var summaries = new ArrayList<String>();
    for (long seed = 1; seed <= 3; seed++) {
      assertEquals(bound, shrunk(wide, seed, pastTheBound));
      summaries.add(pinned(wide, seed, pastTheBound));
    }
    var twoAndAlmost2To64 = "2/18446744073709551615 18446744073709551611/18446744073709551615";
    assertEquals(
        List.of(
            "392 runs, 65 steps, " + twoAndAlmost2To64 + ", 9419accd",
            "389 runs, 61 steps, " + twoAndAlmost2To64 + ", 8c3c2eaa",
            "388 runs, 61 steps, " + twoAndAlmost2To64 + ", ad433618"),
        summaries);
  }

  /**
   * Text where more than five of Java's chars fail, from {@code "aa𐀀𐀀"} and {@code "𐀀𐀀𐀀"}, the
   * latter with a least length of three too: no character past the Basic Multilingual Plane can be
   * lowered or deleted, as either leaves five chars, so each is made two everyday ones, and a round
   * after that finds nothing more. Pinned, so a round that ends before that next one says so.
   */
  @Test
  void textPastThePlaneIsMadeEverydayThenARoundFindsNoMore() {
    long point = StringDomain.choiceOf(0x10000);
    // each character's flag and choice, then the end
    var twoPast = Choices.spanned(untyped(1, 0, 1, 0, 1, point, 1, point, 0));
    var threePast = Choices.spanned(untyped(1, point, 1, point, 1, point, 0));
    assertEquals("aa\uD800\uDC00\uD800\uDC00", new Source(twoPast).draw(strings()));
    assertEquals("\uD800\uDC00".repeat(3), new Source(threePast).draw(strings()));
    Predicate<String> longerThanFive = text -> text.length() > 5;
    var sixEveryday =
        "1/1 0/1112063 1/1 0/1112063 1/1 0/1112063 1/1 0/1112063 1/1 0/1112063 1/1 0/1112063 0/1";
    assertEquals(
        "207 runs, 2 steps, " + sixEveryday + ", 380e6d0b",
        traced(strings(), twoPast.drawn(), longerThanFive, true, 1_000).summary());
    assertEquals(
        "225 runs, 3 steps, " + sixEveryday + ", 3b435c66",
        traced(strings(), threePast.drawn(), longerThanFive, true, 1_000).summary());
    // three drawn with no flag, as a least length of three draws them, then the end
    var leastThree = strings().ofLength(atLeast(3));
    var flagless = Choices.spanned(untyped(point, point, point, 0));
    assertEquals("\uD800\uDC00".repeat(3), new Source(flagless).draw(leastThree));
    assertEquals(
        "243 runs, 4 steps, 0/1112063 0/1112063 0/1112063 1/1 0/1112063 1/1 0/1112063 1/1"
            + " 0/1112063 0/1, eea73a7d",
        traced(leastThree, flagless.drawn(), longerThanFive, true, 1_000).summary());
  }

  /**
   * Groups of names where a group ending in a name six long fails, from seeds 1 to 3: the merge
   * pass deletes an element with the flag of the next only where the next is one, not where the
   * name ends inside its group. Pinned, so a merge tried where no element starts says so.
   */
  @Test
  void aNameEndingInsideItsGroupMergesWithNothing() {
    Predicate<List<List<String>>> endsLong =
        groups ->
            groups.stream()
                .anyMatch(names -> !names.isEmpty() && names.get(names.size() - 1).length() >= 6);
    var summaries = new ArrayList<String>();
    for (long seed = 1; seed <= 3; seed++) {
      summaries.add(pinned(lists(lists(strings())), seed, endsLong));
    }
    var oneGroupOfSix = "1/1 1/1" + " 1/1 0/1112063".repeat(6) + " 0/1 0/1 0/1";
    assertEquals(
        List.of(
            "371 runs, 49 steps, " + oneGroupOfSix + ", 77ddd4a5",
            "501 runs, 178 steps, " + oneGroupOfSix + ", 4beed9ce",
            "350 runs, 44 steps, " + oneGroupOfSix + ", 1547c024"),
        summaries);
  }

  /**
   * A count, then that many numbers, where five or more fail, from forty sevens: halving the count
   * to 5 draws five numbers, not forty, and shifting it down stops at 5 >>> 2, as 5 >>> 3 is the 0
   * already tried. Pinned, so a shift tried past the last nonzero one says so.
   */
  @Test
  void shiftingDownStopsAtTheLastNonzeroShift() {
    var counted =
        Domain.<List<Long>>of(
            "counted",
            source -> {
              long count = source.choice(100);
              var numbers = new ArrayList<Long>();
              for (long each = 0; each < count; each++) {
                numbers.add(source.choice(1000));
              }
              return numbers;
            });
    var start = new long[41];
    start[0] = 40;
    Arrays.fill(start, 1, start.length, 7);
    var fortySevens = Choices.spanned(untyped(start));
    assertEquals(Collections.nCopies(40, 7L), new Source(fortySevens).draw(counted));
    assertEquals(
        "30 runs, 3 steps, 5/100 0/1000 0/1000 0/1000 0/1000 0/1000, 58404e75",
        traced(counted, fortySevens.drawn(), numbers -> numbers.size() >= 5, true, 1_000)
            .summary());
  }

  /** A test that says a candidate failed but not what it drew leaves the start as it is. */
  @Test
  void aFailureThatSaysNothingItDrewIsNoProgress() {
    var start = TypedChoices.parse("1/1 500/1000 0/1");
    var shrunk =
        Shrinker.shrink(
            start, Shrinker.Test.seeing(candidate -> new Shrinker.Ran(null, true)), 100);
    assertEquals(start, shrunk.choices());
  }

  /** A test that says what each candidate drew says a passing one didn't fail. */
  @Test
  void aSeeingTestSaysWhichFailed() {
    var drawn = TypedChoices.parse("7/10");
    assertEquals(
        Optional.empty(),
        Shrinker.Test.seeing(candidate -> new Shrinker.Ran(drawn, false)).failing(drawn));
    assertEquals(
        Optional.of(drawn),
        Shrinker.Test.seeing(candidate -> new Shrinker.Ran(drawn, true)).failing(drawn));
  }

  /** A shrink followed: every candidate it ran, and what it came to. */
  private record Traced(List<String> candidates, Shrinker.Result shrunk) {
    String summary() {
      return "%d runs, %d steps, %s, %08x"
          .formatted(
              candidates.size(),
              shrunk.steps(),
              shrunk.choices().text(),
              String.join(";", candidates).hashCode());
    }
  }

  /**
   * The shrink of {@code start}, drawn by {@code domain}, where {@code fails}: by a test that says
   * what a passing candidate drew where {@code seeing}, else one that says only which failed.
   */
  private static <T> Traced traced(
      Domain<T> domain, TypedChoices start, Predicate<T> fails, boolean seeing, int budget) {
    var candidates = new ArrayList<String>();
    Function<TypedChoices, Shrinker.Ran> run =
        candidate -> {
          candidates.add(candidate.text());
          var source = Choices.spanned(candidate);
          try {
            boolean failed = fails.test(new Source(source).draw(domain));
            return new Shrinker.Ran(source.drawn(), failed);
          } catch (Choices.Overrun | Source.Rejected rejected) {
            return new Shrinker.Ran(source.drawn(), false);
          }
        };
    Shrinker.Test test =
        seeing
            ? Shrinker.Test.seeing(run)
            : candidate -> {
              var ran = run.apply(candidate);
              return ran.failed() ? Optional.ofNullable(ran.drawn()) : Optional.empty();
            };
    return new Traced(candidates, Shrinker.shrink(start, test, budget));
  }

  /** The sum of {@code numbers}, as a long, so that it doesn't overflow. */
  private static long sum(List<Integer> numbers) {
    return numbers.stream().mapToLong(Integer::longValue).sum();
  }

  /**
   * A day a month on and back isn't the same only where {@code plusMonths(1)} clamps it to a
   * month's end, about one day in a hundred, so the least failing day lies past passing ones: from
   * every seed, and from 1997-05-31 and 1999-05-31, where a binary search stopped, it shrinks to
   * the nearest such day to 2001-01-01, the 29th of January (decision 182).
   */
  @Test
  void aDayAMonthOnAndBackShrinksToTheNearestThatFails() {
    Predicate<LocalDate> notTheSameDay = day -> !day.plusMonths(1).minusMonths(1).equals(day);
    var nearest = LocalDate.of(2001, 1, 29);
    assertEquals(nearest, shrunkFrom(dates(), LocalDate.of(1997, 5, 31), notTheSameDay));
    assertEquals(nearest, shrunkFrom(dates(), LocalDate.of(1999, 5, 31), notTheSameDay));
    for (long seed = 1; seed <= 100; seed++) {
      assertEquals(nearest, shrunk(dates(), seed, notTheSameDay), "seed " + seed);
    }
  }

  /**
   * A leap year test that forgets the 400-year rule fails on every 400th year alone: from every
   * seed, and from 1200, 2000 and 2800, which halving can't lower to 400 and a binary search
   * reaches only by passing every year between, it shrinks to 400 (decision 182).
   */
  @Test
  void aYearFailingEvery400thShrinksTo400() {
    Predicate<Integer> forgetsThe400thYear = year -> year % 400 == 0;
    var years = integers().atLeast(1).atMost(3_000);
    for (int stopped : List.of(1_200, 2_000, 2_800)) {
      assertEquals(400, shrunkFrom(years, stopped, forgetsThe400thYear), "from " + stopped);
    }
    for (long seed = 1; seed <= 100; seed++) {
      assertEquals(400, shrunk(years, seed, forgetsThe400thYear), "seed " + seed);
    }
  }

  /**
   * Everyday characters win before the number of choices (decision 43): {@code length()} counts a
   * character past the Basic Multilingual Plane as two chars, so {@code "aa𐀀𐀀"} is six long in
   * four characters, but {@code "aaaaaa"} is simpler. The same holds where a least length draws the
   * first characters with no flag before them.
   */
  @Test
  void aLongStringShrinksToEverydayCharactersThoughTheyTakeMoreChoices() {
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals("aaaaaa", shrunk(strings(), seed, text -> text.length() > 5), "seed " + seed);
      assertEquals(
          "aaaaaa",
          shrunk(strings().ofLength(atLeast(4)), seed, text -> text.length() > 5),
          "seed " + seed);
    }
  }

  @Test
  void everydayCharactersAreTheFirstInStringsOrder() {
    assertEquals('~', StringDomain.pointAt(Characters.EVERYDAY - 1));
    assertTrue(Character.isISOControl(StringDomain.pointAt(Characters.EVERYDAY)));
    assertEquals(Characters.BOUND, StringDomain.CODE_POINTS - 1L);
  }

  /**
   * A sum of 5,000 or more of items up to 1,000 shrinks to five 1,000s, from every seed: lowering
   * or deleting one item alone drops the sum below, so one item's value is gathered into another's.
   */
  @Test
  void aSumOfBoundedItemsShrinksToTheFewestFullOnes() {
    var baskets = lists(integers().atLeast(0).atMost(1_000));
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(
          java.util.Collections.nCopies(5, 1_000),
          shrunk(
              baskets,
              seed,
              basket -> basket.stream().mapToLong(Integer::longValue).sum() >= 5_000),
          "seed " + seed);
    }
  }

  /**
   * A sum that takes fifteen full items shrinks to them too, from every seed and within the budget:
   * items are gathered before the passes that cost runs for each, and the pairs of equal ones wait
   * until the others are stuck (decision 176).
   */
  @Test
  void aSumOfManyItemsShrinksToTheFewestFullOnes() {
    var baskets = lists(integers().atLeast(0).atMost(1_000));
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(
          java.util.Collections.nCopies(15, 1_000),
          shrunk(
              baskets,
              seed,
              basket -> basket.stream().mapToLong(Integer::longValue).sum() >= 15_000),
          "seed " + seed);
    }
  }

  /**
   * Twenty different numbers shrink to 0 to 19 in order, from every seed: a list is put in order in
   * one run, however far each item has to move, where swapping two side by side ran out of budget.
   */
  @Test
  void aListWhoseOrderDoesntMatterShrinksSorted() {
    var baskets = lists(integers().atLeast(0).atMost(1_000));
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(
          IntStream.range(0, 20).boxed().toList(),
          shrunk(baskets, seed, basket -> Set.copyOf(basket).size() >= 20),
          "seed " + seed);
    }
  }

  /** A line of an order, two draws of different kinds. */
  record Line(int quantity, boolean gift) {}

  /**
   * Items of several choices are put in order whole, and with a least size too, where the list's
   * first items have no flag: each line keeps its own gift.
   */
  @Test
  void recordsShrinkSortedWhole() {
    var lines = lists(domain(integers().atLeast(0).atMost(9), any(boolean.class), Line::new));
    for (var orders : List.of(lines, lines.ofSize(atLeast(2)))) {
      for (long seed = 1; seed <= 20; seed++) {
        assertEquals(
            List.of(new Line(3, true), new Line(5, false), new Line(8, true)),
            shrunk(
                orders,
                seed,
                order ->
                    order.containsAll(
                        List.of(new Line(8, true), new Line(5, false), new Line(3, true)))),
            "seed " + seed);
      }
    }
  }

  /** Two texts drawn side by side swap whole, as no swap of two characters puts them in order. */
  @Test
  void fieldsShrinkSortedWhole() {
    var routes = domain(strings(), strings(), List::of);
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(
          List.of("", "a"),
          shrunk(routes, seed, route -> !route.get(0).equals(route.get(1))),
          "seed " + seed);
    }
  }

  /**
   * Where the order is part of what fails, two items side by side are still swapped: the lists with
   * a number then one 10 or more below it shrink to one such pair.
   */
  @Test
  void aListWhoseOrderMattersKeepsWhatFails() {
    var numbers = lists(integers().atLeast(0).atMost(1_000));
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(
          List.of(10, 0),
          shrunk(
              numbers,
              seed,
              drawn ->
                  IntStream.range(1, drawn.size())
                      .anyMatch(at -> drawn.get(at - 1) - drawn.get(at) >= 10)),
          "seed " + seed);
    }
  }

  /**
   * A sum that takes one item and part of another shrinks to the same two from every seed, the rest
   * moved into the later one: a list, a map, and two draws of their own.
   */
  @Test
  void theRestOfASumGoesInTheLastItem() {
    var cents = integers().atLeast(0).atMost(1_000);
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(
          List.of(500, 1_000),
          shrunk(lists(cents), seed, basket -> sum(basket) >= 1_500),
          "seed " + seed);
      assertEquals(
          java.util.Map.of("", 500, "a", 1_000),
          shrunk(maps(strings(), cents), seed, basket -> sum(basket.values()) >= 1_500),
          "seed " + seed);
      assertEquals(
          List.of(0, 901),
          shrunk(domain(cents, cents, List::of), seed, pair -> sum(pair) > 900),
          "seed " + seed);
    }
  }

  private static long sum(Collection<Integer> cents) {
    return cents.stream().mapToLong(Integer::longValue).sum();
  }

  /**
   * A list whose size a {@code flatMap} picked loses the items that don't matter, though the one
   * that does is its last: the size goes down by one with an item deleted.
   */
  @Test
  void aPickedSizeShrinksWithItsItems() {
    Domain<List<Integer>> rows =
        integers().atLeast(0).atMost(9).flatMap(size -> lists(integers()).ofSize(size));
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(
          List.of(0, 5),
          shrunk(rows, seed, row -> row.size() >= 2 && row.stream().anyMatch(item -> item >= 5)),
          "seed " + seed);
    }
  }

  /** A lower size may draw something with no list at all: what's left shrinks on its own. */
  @Test
  void aPickedSizeMayPickNoList() {
    Domain<List<Integer>> rows =
        integers()
            .atLeast(0)
            .atMost(9)
            .flatMap(size ->
                size < 4
                    ? integers().atLeast(7).atMost(7).map(seven -> List.of(seven, seven))
                    : lists(integers()).ofSize(size));
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(
          List.of(7, 7),
          shrunk(rows, seed, row -> row.stream().anyMatch(item -> item >= 5)),
          "seed " + seed);
    }
  }

  /** A long text shrinks to everyday characters within the budget, from every seed. */
  @Test
  void aLongTextShrinksToEverydayCharacters() {
    for (long seed = 1; seed <= 20; seed++) {
      assertEquals(
          "a".repeat(31), shrunk(strings(), seed, text -> text.length() > 30), "seed " + seed);
    }
  }

  /**
   * A choice no lower value of fails is never run at its own value again: each pass that lowers it
   * tries only values below it, the scan up from 1 too.
   */
  @Test
  void aShrinkNeverRunsWhatItStartedFrom() {
    var ran = new ArrayList<TypedChoices>();
    var start = untyped(5);
    Shrinker.shrink(
        start,
        candidate -> {
          ran.add(candidate);
          return candidate.equals(start) ? Optional.of(candidate) : Optional.empty();
        },
        Settings.SHRINK_BUDGET);
    assertFalse(ran.contains(start), () -> "ran " + ran);
  }

  /**
   * A choice divided is progress, so the passes run again: 2800 divided by 7 is 400, and only then
   * does the second choice fail at 0, which only a round tries. Divided, a choice tries no value
   * above the one that failed.
   */
  @Test
  void aChoiceDividedIsProgress() {
    var ran = new ArrayList<TypedChoices>();
    var shrunk =
        Shrinker.shrink(
            TypedChoices.parse("2800/5000 1000/5000"),
            candidate -> {
              ran.add(candidate);
              return failsAtA400th(candidate) ? Optional.of(candidate) : Optional.empty();
            },
            Settings.SHRINK_BUDGET);
    assertEquals("400/5000 0/5000", shrunk.choices().text());
    var divided = ran.indexOf(TypedChoices.parse("400/5000 1000/5000"));
    assertTrue(divided >= 0, () -> "ran " + ran);
    assertTrue(
        ran.subList(divided, ran.size()).stream().allMatch(each -> each.values()[0] <= 400),
        () -> "ran " + ran);
  }

  /**
   * A choice scanned is progress, so the passes run again: 1000 falls to 50 only by the scan up
   * from 1, and only then does the second choice fail at 0, which only a round tries.
   */
  @Test
  void aChoiceScannedIsProgress() {
    var shrunk =
        Shrinker.shrink(
            TypedChoices.parse("1000/5000 1000/5000"),
            candidate -> failsAt50(candidate) ? Optional.of(candidate) : Optional.empty(),
            Settings.SHRINK_BUDGET);
    assertEquals("50/5000 0/5000", shrunk.choices().text());
  }

  /**
   * A choice stepped down is progress, so the passes run again: 1000 falls to 995 only by stepping
   * down, as neither a division nor the scan nor a binary search lands there, and only then does
   * the second choice fail at 0, which only a round tries.
   */
  @Test
  void aChoiceSteppedDownIsProgress() {
    var shrunk =
        Shrinker.shrink(
            TypedChoices.parse("1000/5000 1000/5000"),
            candidate -> failsAt995(candidate) ? Optional.of(candidate) : Optional.empty(),
            Settings.SHRINK_BUDGET);
    assertEquals("995/5000 0/5000", shrunk.choices().text());
  }

  /** A first choice of 1000 or 995, and a second of 1000, or of 0 where the first is 995. */
  private static boolean failsAt995(TypedChoices candidate) {
    var values = candidate.values();
    return values.length == 2
        && (values[0] == 1000 || values[0] == 995)
        && (values[1] == 1000 || (values[0] == 995 && values[1] == 0));
  }

  /** A first choice of 1000 or 50, and a second of 1000, or of 0 where the first is 50. */
  private static boolean failsAt50(TypedChoices candidate) {
    var values = candidate.values();
    return values.length == 2
        && (values[0] == 1000 || values[0] == 50)
        && (values[1] == 1000 || (values[0] == 50 && values[1] == 0));
  }

  /** A first choice a multiple of 400, and a second of 1000, or of 0 where the first is 400. */
  private static boolean failsAtA400th(TypedChoices candidate) {
    var values = candidate.values();
    return values.length == 2
        && values[0] > 0
        && values[0] % 400 == 0
        && (values[1] == 1000 || (values[0] == 400 && values[1] == 0));
  }

  /** A property that fails on everything is asked about each candidate once. */
  @Test
  void aCandidateIsRunOnce() {
    var ran = new ArrayList<TypedChoices>();
    Shrinker.shrink(
        untyped(3, 1, 4, 1, 5),
        candidate -> {
          ran.add(candidate);
          return candidate.size() >= 3 ? Optional.of(candidate) : Optional.empty();
        },
        Settings.SHRINK_BUDGET);
    assertEquals(Set.copyOf(ran).size(), ran.size());
  }

  /**
   * Withdrawals of 1 to 100 that overdraw 100 shrink to two, from every seed: an item drawn from 1
   * is worth one more than its choice, so gathering 2 into 26 beside 73 must carry 2, not 1.
   */
  @Test
  void aSumOfItemsFromOneShrinksToTheFewest() {
    var withdrawals = lists(integers().atLeast(1).atMost(100));
    for (long seed = 1; seed <= 20; seed++) {
      var shrunk =
          shrunk(
              withdrawals,
              seed,
              amounts -> amounts.stream().mapToLong(Integer::longValue).sum() > 100);
      assertEquals(2, shrunk.size(), "seed " + seed + ": " + shrunk);
    }
  }

  /** An operation of a sealed type: its pick sits between an element's flag and its amount. */
  sealed interface Operation permits Deposit, Note {}

  record Deposit(boolean urgent, int amount) implements Operation {}

  record Note() implements Operation {}

  /**
   * Deposits of 1 to 100 that pass 150 shrink to two, from every seed: the element that holds an
   * amount is its flag, the sealed type's pick and a field before the amount, which the spans say,
   * so an amount gathered into another deletes its whole element (decision 108).
   */
  @Test
  void anAmountGatheredDeletesTheWholeElementThatHoldsIt() {
    var operations =
        lists(any(Operation.class).with(Deposit::amount, integers().atLeast(1).atMost(100)));
    for (long seed = 1; seed <= 20; seed++) {
      var shrunk =
          shrunk(
              operations,
              seed,
              done ->
                  done.stream()
                          .mapToLong(each -> each instanceof Deposit deposit ? deposit.amount() : 0)
                          .sum()
                      > 150);
      assertEquals(2, shrunk.size(), "seed " + seed + ": " + shrunk);
    }
  }

  @Test
  void aListWithASumOver100ShrinksToOneElement() {
    assertEquals(
        List.of(101), shrunk(LISTS, 1, xs -> xs.stream().mapToLong(value -> value).sum() > 100));
  }

  @Test
  void aDuplicateShrinksToTwoZeros() {
    assertEquals(List.of(0, 0), shrunk(LISTS, 2, xs -> xs.stream().distinct().count() < xs.size()));
  }

  /**
   * Two strings that differ shrink to the simplest two, and the merge pass tries only whole
   * elements: a string's span inside an element ends where the next element starts too, but isn't
   * one.
   */
  @Test
  void twoDifferentStringsMergeOnlyAsElements() {
    Domain<List<String>> texts = lists(strings()).ofSize(atMost(10));
    Predicate<List<String>> differ = xs -> xs.stream().distinct().count() > 1;
    var result = shrinking(texts, 2, differ);
    assertEquals(List.of("", "a"), new Source(Choices.replay(result.choices())).draw(texts));
    assertEquals(101, result.runs());
  }

  @Test
  void anIntPastABoundShrinksToTheBound() {
    assertEquals(1000, shrunk(integers(), 3, number -> number >= 1000));
    assertEquals(-1000, shrunk(integers(), 3, number -> number <= -1000));
  }

  @Test
  void aDoubleShrinksToAPlainNumber() {
    assertEquals(3.0, shrunk(doubles(), 4, number -> number > 2.5));
    assertEquals(0.5, shrunk(doubles().atLeast(0).lessThan(1), 4, number -> number >= 0.5));
  }

  @Test
  void aStringHoldingAPipeShrinksToThePipe() {
    assertEquals("|", shrunk(strings().ofLength(atMost(30)), 4, text -> text.contains("|")));
  }

  @Test
  void edgeCharactersShrinkToPlainAscii() {
    // whatever the random draw leaned to, the first character in the order that still fails
    for (long seed = 6; seed < 12; seed++) {
      assertEquals(
          "A",
          shrunk(strings(), seed, text -> text.chars().anyMatch(unit -> unit < 'a' || unit > 'z')));
    }
  }

  @Test
  void twoDifferentElementsShrinkToZeroThenOne() {
    assertEquals(
        List.of(0, 1), shrunk(LISTS, 5, xs -> xs.size() >= 2 && !xs.get(0).equals(xs.get(1))));
  }

  @Test
  void shortlexPrefersFewerThenLower() {
    assertTrue(untyped(9).smallerThan(untyped(0, 0)));
    assertTrue(untyped(1, 2).smallerThan(untyped(1, 3)));
    assertTrue(untyped(5).smallerThan(untyped(-1L)));
    assertFalse(untyped(1).smallerThan(untyped(1)));
  }

  @Test
  void theBudgetBoundsTheRuns() {
    var result = Shrinker.shrink(untyped(1, 2, 3, 4, 5, 6, 7, 8, 9), Optional::of, 10);
    assertTrue(result.runs() <= 10);
  }

  /** No pass runs past a budget, wherever it runs out: each is a pass's between two tries. */
  @Test
  void noBudgetIsOverrun() {
    var start = untyped(1, 5, 1, 3, 1, 5, 0);
    for (int budget = 0; budget < 300; budget++) {
      int[] ran = {0};
      var result =
          Shrinker.shrink(
              start,
              candidate -> {
                ran[0]++;
                return candidate.size() == 7 ? Optional.of(candidate) : Optional.empty();
              },
              budget);
      assertTrue(result.runs() <= budget, "budget " + budget);
      assertEquals(ran[0], result.runs());
    }
  }

  /**
   * Numbers as a path draws its names: the first with no flag, each after it after a flag that says
   * there's one more, and a flag of 0 to end. Each number is two choices, a thousand and a rest, so
   * no other pass deletes a number with the flag after it.
   */
  private static final Domain<List<Long>> NAMES =
      new Domain<>() {
        @Override
        List<Long> drawFrom(Source source) {
          var drawn = new java.util.ArrayList<Long>();
          drawn.add(source.draw(Spans.Label.ELEMENT, NUMBER));
          for (int count = 1; count < 5; count++) {
            int flag = source.mark();
            if (!source.flag(0.5)) {
              break;
            }
            drawn.add(source.draw(Spans.Label.ELEMENT, flag, NUMBER));
          }
          return drawn;
        }

        @Override
        String shape() {
          return "names";
        }
      };

  private static final Domain<Long> NUMBER =
      Domain.of(
          "number",
          source -> {
            long number = 0;
            for (int digit = 0; digit < 12; digit++) {
              number = number * 10 + source.choice(9);
            }
            return number;
          });

  /**
   * A list whose failing element is the second, after a first with no flag of its own, shrinks to
   * that element alone: only deleting the first's value with the second's flag gets there (decision
   * 166).
   */
  @Test
  void theElementAfterAFirstWithNoFlagTakesItsPlace() {
    var result = merged(Settings.SHRINK_BUDGET);
    assertEquals(
        List.of(777_777_777_777L), new Source(Choices.replay(result.choices())).draw(NAMES));
    // what the merge pass costs, so a change to how it searches says so
    assertEquals(RUNS_TO_MERGE, result.runs());
  }

  /** A budget that runs out between the merge pass's two tries stops it there. */
  @Test
  void theMergePassKeepsToItsBudget() {
    assertEquals(MERGES_AT, merged(MERGES_AT).runs());
  }

  /** A budget the merge pass runs out of between its two tries at an element. */
  private static final int MERGES_AT = 549;

  private static final int RUNS_TO_MERGE = 971;

  /** 555555555555 then 777777777777, shrunk keeping the second: the first has no flag. */
  private static Shrinker.Result merged(int budget) {
    // the first's digits, a flag, the second's, and the end
    var spanned =
        Choices.spanned(
            untyped(5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 1, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 0));
    new Source(spanned).draw(NAMES);
    return Shrinker.shrink(
        spanned.drawn(),
        candidate -> {
          var source = Choices.spanned(candidate);
          try {
            var names = new Source(source).draw(NAMES);
            return names.contains(777_777_777_777L)
                ? Optional.of(source.drawn())
                : Optional.empty();
          } catch (Choices.Overrun overrun) {
            return Optional.empty();
          }
        },
        budget);
  }
}
