package io.proptastic.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongPredicate;
import org.jspecify.annotations.Nullable;

/**
 * A property's draws brought together once shrinking is stuck (decision 193): where two of them are
 * drawn alike, as many choices under the same bounds, at the last choice they differ at: the higher
 * of the two made equal to the lower, or one or two choices above it there; then both lowered by
 * the same amount there, by twos first, as a whole number's choices step between its signs, then by
 * ones; then either set to its simplest there and the other equal to it, or one or two above. So a
 * list's element is brought together with another's, not the flag that ends the list. A failure
 * that needs {@code b == a + 1} stops, lowering one at a time, wherever the search found it, {@code
 * a = Integer.MAX_VALUE, b = Integer.MIN_VALUE}; brought together it goes on to {@code a = 0, b =
 * 1}. A candidate is kept only where it fails and is simpler than the best so far, as every kept
 * candidate is, so it never keeps a larger input to make a relation.
 *
 * <p>The draws are a property's own when it has several, else the fields of the record its one draw
 * is.
 */
final class Relate {
  /** How far above the lower of two draws the higher is set: equal, then one or two choices up. */
  private static final long[] ABOVE = {0, 1, 2};

  private final Shrinker.Test test;
  private final int budget;
  private final Set<TypedChoices> tried = new HashSet<>();

  /** The best so far, with each draw's span. */
  private TypedChoices current;

  private int runs;
  private int steps;

  private Relate(Shrinker.Test test, TypedChoices start, int budget) {
    this.test = test;
    this.current = start;
    this.budget = budget;
  }

  /** What bringing the draws together found: the best, and what it cost. */
  record Related(TypedChoices current, int steps, int runs) {}

  /**
   * The best from {@code start}, which fails, its draws brought together while that makes it
   * simpler, within {@code budget} runs of {@code test}.
   */
  static Related related(TypedChoices start, Shrinker.Test test, int budget) {
    var relate = new Relate(test, start, budget);
    while (relate.round()) {
      // again from the simpler best, until a round finds nothing
    }
    return new Related(relate.current, relate.steps, relate.runs);
  }

  /** Brings each two draws together, the earlier with each later one: whether any was kept. */
  private boolean round() {
    boolean progress = false;
    int count = draws(current.spans()).size();
    for (int later = 1; later < count; later++) {
      for (int earlier = 0; earlier != later; earlier++) {
        progress |= relate(earlier, later);
      }
    }
    return progress;
  }

  /** Where a draw's choices are, from its first to the place past its last, and its span. */
  record Draw(int from, int to, int span) {}

  /**
   * The draws in {@code spans}: the property's own, at the top, when it has several; else the
   * fields of the record its one draw is, if it is one.
   */
  static List<Draw> draws(Spans spans) {
    var top = inside(spans, -1, Spans.Label.DRAW);
    if (top.size() != 1) {
      return top;
    }
    var records = inside(spans, top.get(0).span(), Spans.Label.RECORD);
    return records.isEmpty() ? List.of() : inside(spans, records.get(0).span(), Spans.Label.FIELD);
  }

  /** The spans labelled {@code label} straight inside {@code parent}, in order. */
  private static List<Draw> inside(Spans spans, int parent, Spans.Label label) {
    var found = new ArrayList<Draw>();
    for (int span = parent + 1; span != spans.size(); span++) {
      if (spans.parent(span) == parent && spans.label(span) == label) {
        found.add(new Draw(spans.from(span), spans.to(span), span));
      }
    }
    return found;
  }

  /**
   * The draws at {@code earlier} and {@code later}, if they're drawn alike but not the same, by the
   * last choice they differ at: the higher made equal to the lower there, then one or two above it,
   * else both lowered together there, else the lower at its simplest there and the higher at it or
   * just above: decision 193's steps, as every edition takes them.
   */
  private boolean relate(int earlier, int later) {
    var draws = draws(current.spans());
    var one = draws.get(earlier);
    var two = draws.get(later);
    var first = segment(one);
    var second = segment(two);
    int place = differs(first, second);
    if (place < 0) {
      return false;
    }
    var byChoices = Comparator.comparing(this::segment, TypedChoices::shortlex);
    var pair = List.of(one, two);
    var low = Collections.min(pair, byChoices);
    var high = Collections.max(pair, byChoices);
    return raise(low, high, place)
        || lowerBoth(one.from() + place, two.from() + place)
        || fromZero(low, high, place);
  }

  /**
   * The last place two draws' choices differ at, where they're as many, each under the same bound;
   * -1 where they aren't, or are the same.
   */
  static int differs(TypedChoices one, TypedChoices two) {
    if (!Arrays.equals(one.bounds(), two.bounds())) {
      return -1;
    }
    int place = one.size() - 1;
    while (place >= 0 && one.value(place) == two.value(place)) {
      place--;
    }
    return place;
  }

  /**
   * The higher draw, {@code high}, made the lower, {@code low}, with its choice at {@code place} as
   * the lower's, then one or two above.
   */
  private boolean raise(Draw low, Draw high, int place) {
    for (long above : ABOVE) {
      var raised = raised(segment(low), place, above);
      if (raised != null && raised.shortlex(segment(high)) < 0 && tryIn(high, raised)) {
        return true;
      }
    }
    return false;
  }

  /** The best's choices from the draw's first to past its last. */
  private TypedChoices segment(Draw draw) {
    return current.slice(draw.from(), draw.to());
  }

  /** {@code low} with its choice at {@code place} {@code above} higher; null past its bound. */
  static @Nullable TypedChoices raised(TypedChoices low, int place, long above) {
    long value = low.value(place) + above;
    boolean within =
        Long.compareUnsigned(value, low.value(place)) >= 0
            && Long.compareUnsigned(value, low.bound(place)) <= 0;
    return within ? low.with(place, value) : null;
  }

  /**
   * The lower of two draws, {@code low}, its choice at {@code place} 0, and the higher, {@code
   * high}, made it, then one or two above it there: where lowering both together can't reach the
   * least pair, as a number's choices step between its signs.
   */
  private boolean fromZero(Draw low, Draw high, int place) {
    var zeroed = segment(low).with(place, 0);
    for (long above : ABOVE) {
      var raised = raised(zeroed, place, above);
      if (raised != null && tryIn(low, zeroed, high, raised)) {
        return true;
      }
    }
    return false;
  }

  /**
   * The choices at {@code first} and {@code second} lowered by the same amount, as far as still
   * fails: by twos first, which keep a number's sign where its choices step between signs, then by
   * ones.
   */
  private boolean lowerBoth(int first, int second) {
    long one = current.value(first);
    long two = current.value(second);
    long least = Collections.min(List.of(one, two), Long::compareUnsigned);
    for (long step : new long[] {2, 1}) {
      long most = Long.divideUnsigned(least, step);
      // kept of the most steps kept back: 0 lowers both by every step, most by none
      LongPredicate lowered =
          kept -> {
            long by = (most - kept) * step;
            var candidate = current.with(first, one - by).with(second, two - by);
            return tryIt(candidate);
          };
      if (most != 0 && (lowered.test(0) || halve(most, lowered))) {
        return true;
      }
    }
    return false;
  }

  /**
   * Between 0, which fails, and {@code most}, which passes: the least that {@code fails} says still
   * fails, each one it tries counted as a run.
   */
  private boolean halve(long most, LongPredicate fails) {
    boolean progress = false;
    long low = 0;
    long high = most;
    while (Long.compareUnsigned(high - low, 1) > 0) {
      long mid = low + ((high - low) >>> 1);
      if (fails.test(mid)) {
        progress = true;
        high = mid;
      } else {
        low = mid;
      }
    }
    return progress;
  }

  /** The best with the draw {@code at}'s choices replaced by {@code by}, as many. */
  private boolean tryIn(Draw at, TypedChoices by) {
    return tryIt(spliced(current, at, by));
  }

  /** The best with each draw's choices replaced, as many. */
  private boolean tryIn(Draw first, TypedChoices one, Draw second, TypedChoices two) {
    return tryIt(spliced(spliced(current, first, one), second, two));
  }

  private static TypedChoices spliced(TypedChoices into, Draw at, TypedChoices by) {
    return TypedChoices.joined(into.slice(0, at.from()), by, into.slice(at.to(), into.size()));
  }

  /**
   * Whether {@code candidate} fails and is simpler than the best: then what it drew is the best.
   * One tried before isn't run again, nor any once the budget is spent.
   */
  private boolean tryIt(TypedChoices candidate) {
    var choices = TypedChoices.of(candidate.values(), candidate.bounds());
    if (runs >= budget || !tried.add(choices)) {
      return false;
    }
    runs++;
    var ran = test.run(choices);
    var drawn = ran.drawn();
    if (ran.failed() && drawn != null && Shrinker.simpler(drawn, current)) {
      current = drawn;
      steps++;
      return true;
    }
    return false;
  }
}
