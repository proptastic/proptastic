package io.proptastic.core;

import io.proptastic.Internal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.LongPredicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Two places changed in one step, tried once no pass and no relation between draws makes progress:
 * an element deleted and the numbers past it lowered, as an index into a list is one less once an
 * element before it goes; an amount moved from a number to the next, as where only their sum
 * matters; a date-time moved to the last time of the next day nearer the anchor; and two
 * neighbouring runs of choices swapped, as a tree's branches are. Changing either place alone
 * passes, so every other pass stops short of these. Last, a number lowered while a later choice,
 * under any bound, is raised, as where a tree's key can go to its simplest only if another takes
 * its place; and a run of choices deleted while one after it moves by one, as a term's variable
 * counts one binder fewer once the binder goes.
 */
@Internal
public final class Together extends Stage {
  /**
   * The most runs these moves take before they give up, and the most candidates one of them looks
   * at, as a long input has very many pairs.
   */
  private static final int MOST_RUNS = 400;

  /**
   * The most runs moving amounts takes in a turn before shrinking is stuck: enough for a pair of
   * 64-bit numbers, and little of the budget where a long list has many pairs and none helps.
   */
  private static final int MOST_MOVING = 100;

  /** The longest run of choices swapped or deleted, as long as the longest a pass deletes. */
  private static final int LONGEST = 8;

  private Together(Shrinker.Test test, TypedChoices start, int budget) {
    super(test, start, budget);
  }

  private Together(Shrinker.Test test, TypedChoices start, int budget, Set<Object> tried) {
    super(test, start, budget, tried);
  }

  /**
   * The first simpler failure from {@code start}, which fails, that changing two places at once
   * gives, or {@code start}, within {@code budget} runs of {@code test}.
   */
  public static Shrinker.Result together(TypedChoices start, Shrinker.Test test, int budget) {
    var together = new Together(test, start, Math.min(budget, MOST_RUNS));
    boolean progress =
        together.deleteAndLower()
            || together.moveToNext()
            || together.endDaysNearer()
            || together.swapNeighbours()
            || together.lowerAndRaise();
    if (!progress) {
      together.deleteAndMove();
    }
    return together.found();
  }

  /**
   * The simplest failure from {@code start}, which fails, that moving an amount from a number to
   * the next gives, again and again while it does, within {@code budget} runs of {@code test}, part
   * way through a shrink that has run {@code tried}: none of those runs again.
   */
  static Shrinker.Result moved(
      TypedChoices start, Shrinker.Test test, int budget, Set<Object> tried) {
    var together = new Together(test, start, Math.min(budget, MOST_MOVING), tried);
    boolean progress = true;
    while (progress) {
      progress = together.moveToNext();
    }
    return together.found();
  }

  /** The first of {@code candidates} that fails and is simpler: whether one was. */
  private boolean first(Stream<TypedChoices> candidates) {
    return candidates.limit(MOST_RUNS).anyMatch(this::tryIt);
  }

  /** Each element deleted, with the numbers left lowered. */
  private boolean deleteAndLower() {
    var best = current;
    var spans = best.spans();
    return first(
        IntStream.range(0, spans.size())
            .filter(span -> spans.label(span) == Spans.Label.ELEMENT)
            .mapToObj(span -> without(best, spans.from(span), spans.to(span)))
            .flatMap(Together::loweredByOne));
  }

  private static TypedChoices without(TypedChoices choices, int from, int to) {
    return TypedChoices.joined(choices.slice(0, from), choices.slice(to, choices.size()));
  }

  /** Every number in {@code left} lowered by one, then one of them; nothing where there's none. */
  private static Stream<TypedChoices> loweredByOne(TypedChoices left) {
    int[] numbers = numbers(left).filter(at -> left.value(at) != 0).toArray();
    var each = Arrays.stream(numbers).mapToObj(at -> new int[] {at});
    return Stream.concat(Stream.of(numbers), each)
        .filter(places -> places.length > 0)
        .map(places -> lowered(left, places));
  }

  /** Where {@code choices} has a number, a choice with more than two values, not a flag. */
  private static IntStream numbers(TypedChoices choices) {
    return IntStream.range(0, choices.size())
        .filter(at -> Long.compareUnsigned(choices.bound(at), 1) > 0);
  }

  private static TypedChoices lowered(TypedChoices choices, int... places) {
    var values = choices.values();
    for (int at : places) {
      values[at]--;
    }
    return TypedChoices.of(values, choices.bounds());
  }

  /**
   * An amount taken off each number and added to the next, where they mean alike, as under one
   * bound, or two ranges of a type with one most, from 0 up: twos first, which keep its sign.
   */
  private boolean moveToNext() {
    var best = current;
    int[] numbers = numbers(best).toArray();
    return IntStream.range(1, numbers.length)
        .filter(next -> best.shareAmounts(numbers[next - 1], numbers[next]))
        .anyMatch(next ->
            moveBetween(numbers[next - 1], numbers[next], 2)
                || moveBetween(numbers[next - 1], numbers[next], 1));
  }

  /**
   * As many times {@code step} taken off the choice at {@code first} and added to the one at {@code
   * next} as still fails; {@code next} stops at its bound, which an amount past it reaches.
   */
  private boolean moveBetween(int first, int next, long step) {
    var start = current;
    long one = start.value(first);
    long most = Long.divideUnsigned(one, step);
    // kept of the most steps kept back: 0 moves every step, most none
    LongPredicate moved =
        kept -> {
          long by = (most - kept) * step;
          var best = current;
          return next < best.size()
              && tryIt(best.with(first, one - by).with(next, raised(start, next, by)));
        };
    return most != 0 && (moved.test(0) || halve(most, moved));
  }

  /** The choice at {@code at} raised {@code by}, or its bound where that's past it. */
  private static long raised(TypedChoices choices, int at, long by) {
    long value = choices.value(at);
    var room = List.of(by, choices.bound(at) - value);
    return value + Collections.min(room, Long::compareUnsigned);
  }

  /**
   * How far below a day's place the next day nearer the anchor is: two while places step between
   * the days either side of it, one past the end of the shorter side.
   */
  private static final List<Long> NEARER = List.of(2L, 1L);

  /**
   * Each date-time in turn moved to the next day nearer the anchor, at that day's last time: where
   * that day fails only from some time on, its midnight passes, so neither the day nor the time
   * goes lower alone (decision 227).
   */
  private boolean endDaysNearer() {
    boolean progress = false;
    for (int nth = 0; nth < current.days().length; nth++) {
      progress |= endADayNearer(current.days()[nth]);
    }
    return progress;
  }

  /** The day whose place is at {@code day} moved nearer the anchor, and its time to the last. */
  private boolean endADayNearer(int day) {
    var best = current;
    return first(
        NEARER.stream()
            .filter(nearer -> Long.compareUnsigned(nearer, best.value(day)) <= 0)
            .map(nearer -> atItsLastTime(best, day, best.value(day) - nearer)));
  }

  /** {@code best} with the day at {@code day} at {@code place}, and the time on it the last. */
  private static TypedChoices atItsLastTime(TypedChoices best, int day, long place) {
    var bounds = best.bounds();
    // any time's bound, as best's day may be a bound's own: a draw holds it to the day's
    bounds[day + 1] = -1;
    return TypedChoices.of(best.with(day, place).with(day + 1, -1).values(), bounds);
  }

  /** Where two neighbouring runs of choices are: the second starts where the first ends. */
  private record Neighbours(int from, int middle, int to) {}

  /**
   * Each two neighbouring runs of choices swapped, where they start under one bound, as two draws
   * of one kind do, and that puts the smaller first. A date's day and its zone don't mean alike.
   */
  private boolean swapNeighbours() {
    var best = current;
    int count = best.size();
    return first(
        IntStream.range(0, count)
            .boxed()
            .flatMap(from ->
                ends(from, count)
                    .filter(middle -> middle < count && best.bound(from) == best.bound(middle))
                    .boxed()
                    .flatMap(middle ->
                        ends(middle, count).mapToObj(to -> new Neighbours(from, middle, to))))
            .filter(at -> swapped(best, at).shortlex(best.slice(at.from(), at.to())) < 0)
            .map(at ->
                TypedChoices.joined(
                    best.slice(0, at.from()), swapped(best, at), best.slice(at.to(), count))));
  }

  /** How far a number is lowered, and a later choice raised, in one step. */
  private record Trade(boolean toZero, long up) {
    /** What {@code value} is lowered to, itself where this leaves it: one lower than 1 is 0. */
    long lowered(long value) {
      return toZero ? 0 : value == 1 ? 1 : value - 1;
    }
  }

  private static final List<Trade> TRADES =
      List.of(new Trade(true, 1), new Trade(false, 1), new Trade(false, 2));

  /** Each number that isn't 0 lowered, with each choice after it raised, within its bound. */
  private boolean lowerAndRaise() {
    var best = current;
    int[] numbers = numbers(best).filter(at -> best.value(at) != 0).toArray();
    return first(
        TRADES.stream()
            .flatMap(trade ->
                Arrays.stream(numbers)
                    .filter(at -> trade.lowered(best.value(at)) != best.value(at))
                    .boxed()
                    .flatMap(at -> raisedLater(best, at, trade))));
  }

  /** {@code best} with the number at {@code at} lowered, and one choice after it raised. */
  private static Stream<TypedChoices> raisedLater(TypedChoices best, int at, Trade trade) {
    var lowered = best.with(at, trade.lowered(best.value(at)));
    return IntStream.range(at + 1, best.size())
        .filter(later -> fits(best, later, trade.up()))
        .mapToObj(later -> lowered.with(later, best.value(later) + trade.up()));
  }

  /** Whether the choice at {@code at} raised {@code by} is within its bound. */
  private static boolean fits(TypedChoices choices, int at, long by) {
    return Long.compareUnsigned(by, choices.bound(at) - choices.value(at)) <= 0;
  }

  /**
   * Each run of choices deleted, the longest first, with one choice after it one lower; then each
   * with one after it one higher.
   */
  private void deleteAndMove() {
    var best = current;
    if (!first(deletedAnd(best, -1))) {
      first(deletedAnd(best, 1));
    }
  }

  /**
   * {@code best} less each run of choices, the longest first, with each choice after it in turn
   * moved {@code by}; none that would wrap.
   */
  private static Stream<TypedChoices> deletedAnd(TypedChoices best, int by) {
    int count = best.size();
    long last = by == 1 ? -1 : 0;
    return IntStream.iterate(LONGEST, length -> length > 0, length -> length - 1)
        .boxed()
        .flatMap(length ->
            IntStream.rangeClosed(length, count)
                .boxed()
                .flatMap(to ->
                    IntStream.range(to, count)
                        .filter(at -> best.value(at) != last)
                        .mapToObj(at -> without(moved(best, at, by), to - length, to))
                        .filter(left -> !findsAnEdge(left, best))));
  }

  /**
   * Whether the first choice {@code left} changes of {@code best} was {@code 0/0}, which nothing
   * but an edge changes: a draw that found none. An edge takes fewer choices, but reads no simpler.
   */
  private static boolean findsAnEdge(TypedChoices left, TypedChoices best) {
    // left is the shorter, so they differ within best
    return best.bound(Arrays.mismatch(left.values(), best.values())) == 0;
  }

  /**
   * {@code best} with the choice at {@code at} moved {@code by}, past its bound too, which what's
   * deleted may have held down: a draw holds it to its own.
   */
  private static TypedChoices moved(TypedChoices best, int at, int by) {
    long value = best.value(at) + by;
    var bounds = best.bounds();
    bounds[at] = Collections.max(List.of(bounds[at], value), Long::compareUnsigned);
    return TypedChoices.of(best.with(at, value).values(), bounds);
  }

  /** Each place a run from {@code from} can end at, of {@code count} choices. */
  private static IntStream ends(int from, int count) {
    return IntStream.rangeClosed(from + 1, Math.min(count, from + LONGEST));
  }

  private static TypedChoices swapped(TypedChoices best, Neighbours at) {
    return TypedChoices.joined(
        best.slice(at.middle(), at.to()), best.slice(at.from(), at.middle()));
  }
}
