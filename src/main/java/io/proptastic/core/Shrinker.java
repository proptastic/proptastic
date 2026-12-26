package io.proptastic.core;

import io.proptastic.Internal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.LongPredicate;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * Shrinks a failing choice sequence, knowing nothing of the domains that read it but each choice's
 * bound. A candidate is kept when the property still fails on it and the choices it actually drew
 * are simpler: fewer characters past printable ASCII, which a character's bound tells, then
 * shortlex order, fewer choices, then lower. A draw that found an edge is ordered by the choices
 * its domain's plain path draws the same value from, so an edge is no simpler than its value;
 * between two ways to draw the same values, no edge is simpler, then shortlex. Passes repeat until
 * none makes progress or the budget is spent, and a candidate tried once isn't run again, as it
 * can't come out simpler than it did:
 *
 * <ol>
 *   <li>delete a run of choices, of each length from 8 to 1 (a list's element goes as its flag and
 *       its own choices, two for a list of numbers, three for a map's entry), then each draw's span
 *       longer than that, as the draws that read the choices say;
 *   <li>spread a choice's value over the room the others of its bound have, deleting the element,
 *       entry or step that holds it, whatever sits between its flag and the value: a sum of items
 *       up to a bound shrinks to the fewest full ones, and a stateful test's steps to the fewest;
 *   <li>set a run to 0, then each draw's span longer than 8;
 *   <li>put a list's elements, a map's entries or a stateful test's steps in order, the lowest
 *       first: all at once, or, where that passes, each two side by side; and so a record's fields
 *       and a property's draws;
 *   <li>lower each choice: to 0, by binary search, then by halving it again while that still fails,
 *       as a failure can come and go along the way (1 to 9 cents in every hundred), where a binary
 *       search lands wherever the last pass in its path was; and, once the other passes are stuck,
 *       by stepping down a few at a time, past values a filter rejects;
 *   <li>move as much of a choice as fits into the next of its bound, {@code [700, 800]} to {@code
 *       [500, 1000]}: lowering either alone drops their sum;
 *   <li>swap two nearby choices of one bound when the later is lower, {@code [1, 0]} to {@code [0,
 *       1]}: no lowering of one choice gets there;
 *   <li>swap a character past printable ASCII for as many {@code a}s as its length counts;
 *   <li>once the others are stuck, lower two equal choices of one bound together, as {@code [x, x]}
 *       needs both to stay equal: a list of full items has a pair for every two of them, so this
 *       waits until there are fewest;
 *   <li>once that is stuck too, lower each choice a filter drew by a binary search whose every
 *       candidate draws the filter's attempt again after it, the choice one higher each time, up to
 *       99 times: a value the filter rejects reads as a pass to the other passes, so under a filter
 *       that keeps few, a search stops where the values below it are rejected;
 *   <li>then try each choice divided by 8 down to 3, the lowest first, then at 1 up to 63, keeping
 *       the first that fails, before stepping it down: a binary search finds a choice's least
 *       failing value only where every value above it fails too, so where only a few fail, a year
 *       every 400th, it stops at a failing value whose neighbour below passes;
 *   <li>then lower a wide value as one number: a choice and the 64-bit choices after it, where
 *       lowering one choice alone can't borrow from the one before, so {@code [1, 0]} reaches
 *       {@code [0, 2]};
 *   <li>with it, delete an element's value together with the flag that starts the next element, the
 *       elements after it moving up by one, as when the element after a long first one is what
 *       fails: deleting either element alone, or lowering the first, gets no shorter failing list;
 *   <li>and lower a list's size, picked just before it, with one of its items deleted: a lower size
 *       alone drops the last item, which may be the one that fails;
 *   <li>once even those are stuck, draw each edge by its domain's plain path, the same values: an
 *       edge shrinks among its kind first, then leaves it for any smaller value that fails;
 *   <li>and last, draw each plain value that is an edge as that edge, and shrink again from there,
 *       keeping what that finds if it's simpler: a leap day drawn plainly shrinks among the leap
 *       days, as one drawn as an edge does.
 * </ol>
 *
 * Choices under different bounds come from different draws (a list's flag and its element), so the
 * passes that take two choices leave such pairs alone: their values mean different things.
 */
@Internal
public final class Shrinker {
  /** Runs the property on a candidate: the choices it drew if it failed, empty if it passed. */
  @Internal
  @FunctionalInterface
  public interface Test {
    /** The choices {@code candidate} drew if it failed, empty if it passed. */
    Optional<TypedChoices> failing(TypedChoices candidate);

    /**
     * What {@code candidate} drew, and whether it failed: a test that says only {@link #failing}
     * drew nothing the shrinker can see when it passed.
     */
    default Ran run(TypedChoices candidate) {
      var drawn = failing(candidate);
      return new Ran(drawn.orElse(null), drawn.isPresent());
    }

    /**
     * What a candidate tree drew, each branch from its own choices, and whether it failed: a test
     * that can't replay one says it passed.
     */
    default Ran run(Branches candidate) {
      return new Ran(null, false);
    }

    /** A test that runs each candidate's replay as {@code run} does, a tree's too. */
    static Test replaying(Function<Choices, Ran> run) {
      return new Test() {
        @Override
        public Optional<TypedChoices> failing(TypedChoices candidate) {
          var ran = run(candidate);
          return ran.failing();
        }

        @Override
        public Ran run(TypedChoices candidate) {
          return run.apply(Choices.spanned(candidate));
        }

        @Override
        public Ran run(Branches candidate) {
          return run.apply(candidate.replay());
        }
      };
    }

    /** A test that says what each candidate drew, passing or failing, as {@code run} does. */
    static Test seeing(Function<TypedChoices, Ran> run) {
      return new Test() {
        @Override
        public Optional<TypedChoices> failing(TypedChoices candidate) {
          var ran = run(candidate);
          return ran.failing();
        }

        @Override
        public Ran run(TypedChoices candidate) {
          return run.apply(candidate);
        }
      };
    }
  }

  /** What a candidate drew, if known, and whether it failed. */
  @Internal
  public record Ran(@Nullable TypedChoices drawn, boolean failed) {
    /** What it drew if it failed, where that's known. */
    Optional<TypedChoices> failing() {
      return failed ? Optional.ofNullable(drawn) : Optional.empty();
    }
  }

  /** Every span from 8 to 1: an element of any shape up to 8 choices goes in one deletion. */
  private static final int[] SPANS = {8, 7, 6, 5, 4, 3, 2, 1};

  /** How far below a choice {@link #stepDown} looks for a value that fails. */
  private static final long STEPS = 8;

  /** The most {@link #divideEach} divides a choice by, tried first, as it gives the lowest. */
  private static final long MOST_DIVIDED = 8;

  /** The least {@link #divideEach} divides a choice by: 2 is halving, which a round does. */
  private static final long LEAST_DIVIDED = 3;

  /** One past the highest value {@link #scanEachUp} tries a choice at. */
  private static final long SCANNED = 64;

  /**
   * How many runs go by between rounds of passes before the property's draws are brought together,
   * and an amount moved from a number to the next, though the passes aren't stuck: two draws that
   * must stay one apart, or whose sum must stay above some limit, go down a little each round, and
   * spent the whole budget on the way, where these take some 20 runs, or 100.
   */
  private static final int RELATED_EVERY = 500;

  /** How many times the budget a recursive value's shrink takes, as {@link Reshape} needs more. */
  private static final int BRANCHING = 2;

  private final Test test;
  private final int budget;
  private long[] best;
  private long[] bounds;

  /** The best so far, with the plain choices of any edge it drew. */
  private TypedChoices current;

  /** Whether this shrinks from another's edges, so it doesn't do so again. */
  private boolean nested;

  /** Every candidate run so far: one that passed, or came out no simpler, would again. */
  private final Set<Object> tried = new HashSet<>();

  private int runs;
  private int steps;

  private Shrinker(Test test, TypedChoices start, int budget) {
    this.test = test;
    this.best = start.values();
    this.bounds = start.bounds();
    this.current = start;
    this.budget = budget;
  }

  /** What shrinking found, and what it cost. */
  @Internal
  public record Result(TypedChoices choices, int steps, int runs) {
    /** What {@code next} found from here, and what both cost. */
    Result then(Result next) {
      return new Result(next.choices, steps + next.steps, runs + next.runs);
    }
  }

  /** The smallest failing sequence found from {@code start}, within {@code budget} runs. */
  public static Result shrink(TypedChoices start, Test test, int budget) {
    var shrinker = new Shrinker(test, start, budget);
    shrinker.run();
    return new Result(
        TypedChoices.of(shrinker.best, shrinker.bounds), shrinker.steps, shrinker.runs);
  }

  /**
   * {@link #shrink}, the property's draws brought together, then an amount moved from a number to
   * the next, then each edge drawn plainly, after the round in which each {@link #RELATED_EVERY}
   * runs have gone by; the draws brought together again once it's stuck; and once that's stuck too,
   * two places changed at once, then a recursive value's shape; then shrunk again from there while
   * any makes the best simpler, all within {@code most} runs, or twice that for a recursive value.
   * A shrink stuck before then runs the shared passes as {@link #shrink} does, so their traces are
   * its.
   */
  public static Result shrinkRelated(TypedChoices start, Test test, int most) {
    int budget = Reshape.applies(start) ? most * BRANCHING : most;
    var best = new Result(start, 0, 0);
    int steps = -1;
    // each within what's left of the budget, which ends them all once it's spent
    while (best.steps() != steps) {
      var alone = new Shrinker(test, best.choices(), budget - best.runs());
      alone.runRelating();
      best = best.then(new Result(alone.current, alone.steps, alone.runs));
      steps = best.steps();
      best = best.then(Relate.related(best.choices(), test, budget - best.runs()));
      if (best.steps() == steps) {
        best = best.then(Together.together(best.choices(), test, budget - best.runs()));
      }
      if (best.steps() == steps) {
        best = best.then(Reshape.reshaped(best.choices(), test, budget - best.runs()));
      }
    }
    var choices = best.choices();
    return new Result(
        TypedChoices.of(choices.values(), choices.bounds()), best.steps(), best.runs());
  }

  private void run() {
    boolean progress = true;
    while (progress && runs < budget) {
      progress = roundOfAll();
    }
  }

  /**
   * {@link #run}, the numbers ranked before the first round and after each (decision 203), and the
   * draws brought together, then an amount moved between numbers (decision 212), then each edge
   * drawn plainly (decision 215), each {@link #RELATED_EVERY} runs. All share what has been tried
   * (decision 220), so none runs a candidate another has.
   */
  private void runRelating() {
    int next = RELATED_EVERY;
    renumber();
    while (roundOfAll()) {
      renumber();
      if (runs >= next) {
        goOnFrom(Relate.related(current, test, budget - runs, tried));
        goOnFrom(Together.moved(current, test, budget - runs, tried));
        plainer();
        next = runs + RELATED_EVERY;
      }
    }
  }

  /** What another stage found from the best so far, the best from now, and its cost. */
  private void goOnFrom(Result found) {
    runs += found.runs();
    steps += found.steps();
    current = found.choices();
    best = current.values();
    bounds = current.bounds();
  }

  /** Every number made its rank among those of its bound, where that still fails. */
  private void renumber() {
    for (var ranked : Renumber.renumbered(TypedChoices.of(best, bounds))) {
      if (tryIt(ranked.values(), ranked.bounds())) {
        return;
      }
    }
  }

  /** A round of every pass, then, where none made progress, the dearer ones: whether any did. */
  private boolean roundOfAll() {
    boolean progress = round();
    // The dearest passes, and rarely needed: only once the others are stuck.
    progress = progress || lowerTogether();
    progress = progress || rarer();
    progress = progress || plainer();
    return progress || amongEdges();
  }

  /** Every pass of a round runs, whether or not one before it made progress. */
  private boolean round() {
    boolean progress = deleteSpans();
    progress |= deleteLongSpans();
    // Before the passes that cost runs for each item, so there are fewest of them.
    progress |= gatherEach();
    progress |= zeroSpans();
    progress |= zeroLongSpans();
    progress |= sortItems();
    progress |= lowerEach();
    progress |= fillLater();
    progress |= swapCloser();
    progress |= everydayEach();
    return progress;
  }

  private boolean rarer() {
    // Before stepping down, which can't cross a gap wider than its few steps.
    boolean progress = lowerFilteredEach();
    progress |= divideEach();
    progress |= scanEachUp();
    progress |= stepEachDown();
    progress |= lowerWideEach();
    progress |= mergeElements();
    progress |= lowerSizes();
    return progress;
  }

  /**
   * Deletes each element's value with the flag that starts the element after it, so the next
   * element's value takes its place: {@code [long hazard name, ".gIt"]} becomes {@code [".gIt"]}
   * where neither element's deletion alone fails (decision 166). An element is a list's, a set's or
   * a string's, as the spans say; the flag is the next element's first choice.
   */
  private boolean mergeElements() {
    boolean progress = false;
    for (int span = 0; span < current.spans().size(); span++) {
      var spans = current.spans();
      // an element another starts right after: its flag is there, so before the end
      if (spans.label(span) == Spans.Label.ELEMENT
          && startsElement(spans, spans.to(span))
          && mergeAt(spans.from(span), spans.to(span))) {
        progress = true;
        span--;
      }
    }
    return progress;
  }

  /**
   * Deletes the element at {@code from}, up to {@code to}, where the next element's flag is, its
   * value with that flag: after the element's own flag, as a list's elements each have one, or from
   * its start, as an element drawn with none does, such as a path's first name.
   */
  private boolean mergeAt(int from, int to) {
    for (int value = from + 1; value >= from && runs < budget; value--) {
      int length = to + 1 - value;
      if (tryIt(without(best, value, length), without(bounds, value, length))) {
        return true;
      }
    }
    return false;
  }

  /** Whether an element's span starts at {@code at}, after the one that ends there. */
  private static boolean startsElement(Spans spans, int at) {
    int next = spans.innermost(at, ELEMENTS);
    return next != -1 && spans.from(next) == at;
  }

  /** An element of a list, a set or a string. */
  private static final Set<Spans.Label> ELEMENTS = EnumSet.of(Spans.Label.ELEMENT);

  /**
   * The best's plain values that are edges each drawn as that edge, shrunk again from there with
   * what's left of the budget, and taken if what that finds is simpler: so a value only an edge
   * gives shrinks among the edges whether it was found plainly or as an edge (decision 80).
   */
  private boolean amongEdges() {
    var asEdges = current.asEdges();
    if (asEdges == null || nested || runs >= budget) {
      return false;
    }
    runs++;
    var start = test.failing(asEdges);
    if (start.isEmpty()) {
      return false;
    }
    var inner = new Shrinker(test, start.get(), budget - runs);
    inner.nested = true;
    inner.run();
    runs += inner.runs;
    if (!simpler(inner.current, current)) {
      return false;
    }
    current = inner.current;
    best = current.values();
    bounds = current.bounds();
    steps += inner.steps + 1;
    return true;
  }

  /**
   * The best's edges each drawn by its domain's plain path, the same values: tried once the other
   * passes are stuck, so an edge has shrunk among its kind, and taken, as no edge is simpler, so
   * the passes go on from the plain choices to any smaller value that fails (decision 80).
   */
  private boolean plainer() {
    if (!current.edged() || runs >= budget) {
      return false;
    }
    var plain = current.plain();
    return tryIt(plain.values(), plain.bounds());
  }

  /**
   * Swaps each character past printable ASCII for two {@code a}s, a string's flag and character, or
   * for one where a string's least length draws no flag: {@code length() > 5} fails on {@code
   * "aa𐀀𐀀"}, as a character past the Basic Multilingual Plane is two of Java's chars, and {@code
   * "aaaaaa"} is simpler, though longer.
   */
  private boolean everydayEach() {
    boolean progress = false;
    for (int at = 0; at < best.length && runs < budget; at++) {
      if (Characters.unusual(best, bounds, at)) {
        progress |=
            tryInserting(at, new long[] {1, 0}, new long[] {1, Characters.BOUND})
                || tryInserting(at, new long[] {0}, new long[] {Characters.BOUND});
      }
    }
    return progress;
  }

  /**
   * The choice at {@code at} made {@code a}, with {@code values} typed by {@code typed} after it.
   */
  private boolean tryInserting(int at, long[] values, long[] typed) {
    var candidate = inserted(best, at, values);
    candidate[at] = 0;
    return tryIt(candidate, inserted(bounds, at, typed));
  }

  private static long[] inserted(long[] into, int at, long[] values) {
    var out = new long[into.length + values.length];
    System.arraycopy(into, 0, out, 0, at + 1);
    System.arraycopy(values, 0, out, at + 1, values.length);
    System.arraycopy(into, at + 1, out, at + 1 + values.length, into.length - at - 1);
    return out;
  }

  /**
   * Empties each choice into the room the others of its bound have, up to their bound, and deletes
   * it with the flag that drew it: a sum of 5,000 of items up to 1,000 shrinks to five 1,000s,
   * where lowering or deleting any one item alone drops the sum below and passes. An item drawn
   * from 1, whose choice is one less than its value, is spread as one more than its choice too:
   * withdrawals of 2 and 26 against 73 gather to one of 28, where 27 falls short. Each choice is
   * one or two runs a round.
   */
  private boolean gatherEach() {
    boolean progress = false;
    for (int from = best.length - 1; from > 0 && runs < budget; from--) {
      if (from < best.length && Long.compareUnsigned(bounds[from], 1) > 0) {
        var item = itemOf(from);
        if (item != null) {
          progress |= (best[from] > 0 && spread(from, item, 0)) || spread(from, item, 1);
        }
      }
    }
    return progress;
  }

  /**
   * Moves as much of each choice as fits into the next of its bound, the last two first: items that
   * must reach 1,500 shrink to 500 and 1,000 rather than 700 and 800, as lowering either alone
   * drops the sum below (decision 176). Each is one run a round.
   */
  private boolean fillLater() {
    boolean progress = false;
    for (int from = best.length; from-- > 0; ) {
      int to = nextOfItsBound(from);
      if (to != -1) {
        long moved = Math.min(best[from], bounds[to] - best[to]);
        if (moved > 0) {
          var candidate = best.clone();
          candidate[from] -= moved;
          candidate[to] += moved;
          progress |= tryIt(candidate);
        }
      }
    }
    return progress;
  }

  /** The next choice of the bound {@code at} has, a number's and not a flag's; -1 if none. */
  private int nextOfItsBound(int at) {
    for (int next = at + 1; next < best.length; next++) {
      if (bounds[at] > 1 && bounds[next] == bounds[at]) {
        return next;
      }
    }
    return -1;
  }

  /**
   * Lowers a size picked just before its list by one, with one of the list's items deleted: under
   * {@code flatMap(n -> lists(…).ofSize(n))} a lower size alone drops the last item, which may be
   * the one that fails, and deleting an item alone leaves the list short (decision 176).
   */
  private boolean lowerSizes() {
    return eachSpan(this::lowerSize);
  }

  private boolean lowerSize(int parent) {
    boolean progress = false;
    for (int item = 0; sizes(parent, item); ) {
      var deleted = itemsIn(parent, ITEMS).get(item);
      var values = best.clone();
      values[current.spans().from(parent) - 1]--;
      if (tryIt(
          without(values, deleted.from(), deleted.length()),
          without(bounds, deleted.from(), deleted.length()))) {
        progress = true;
      } else {
        item++;
      }
    }
    return progress;
  }

  /**
   * Whether {@code parent} has this {@code item} and a choice above 0 just before it, which may be
   * its size: a lower one may have drawn something else, with no such list.
   */
  private boolean sizes(int parent, int item) {
    var spans = current.spans();
    return item < itemsIn(parent, ITEMS).size()
        && spans.from(parent) > 0
        && best[spans.from(parent) - 1] != 0;
  }

  /** Whether {@code pass} made progress in any of the best's spans, as it makes them. */
  private boolean eachSpan(IntPredicate pass) {
    boolean progress = false;
    for (int span = 0; span < current.spans().size(); span++) {
      progress |= pass.test(span);
    }
    return progress;
  }

  /** The choices an item is: from its flag, if it has one, to its last; or none. */
  private record Item(int from, int length) {}

  /** What a gathered item is: an element, an entry or a step, as the spans say. */
  private static final Set<Spans.Label> ITEMS =
      EnumSet.of(Spans.Label.ELEMENT, Spans.Label.ENTRY, Spans.Label.STEP);

  private static final Set<Spans.Label> FIELDS = EnumSet.of(Spans.Label.FIELD);

  private static final Set<Spans.Label> DRAWS = EnumSet.of(Spans.Label.DRAW);

  /** The parent of a property's draws, which no other span holds. */
  private static final int TOP = -1;

  /**
   * The item the choice at {@code from} is part of: the innermost element, entry or step that holds
   * it, as the draws' spans say, however many choices sit between its flag and this one, a step's
   * pick of a sealed type's subtype or the account it's on among them (decision 108). Where no span
   * says, as for choices written by hand, the choice and its flag, the choice of bound 1 before it
   * past any of bound 0, which could be nothing else and say nothing, such as a stateful step's
   * kind when there is one kind ({@code [1, 0, 7]} for {@code add(7)}); null if no flag is there.
   */
  private @Nullable Item itemOf(int from) {
    var spans = current.spans();
    int span = spans.innermost(from, ITEMS);
    if (span >= 0) {
      return new Item(spans.from(span), spans.length(span));
    }
    int flag = from - 1;
    while (flag > 0 && bounds[flag] == 0) {
      flag--;
    }
    return bounds[flag] == 1 ? new Item(flag, from - flag + 1) : null;
  }

  /**
   * {@code from}'s value and {@code extra} spread over the room the choices of its bound outside
   * its {@code item} have, first come first filled, then the item deleted; nothing if they haven't
   * room for it.
   */
  private boolean spread(int from, Item item, long extra) {
    var values = best.clone();
    long left = values[from] + extra;
    for (int to = 0; to < values.length && left > 0; to++) {
      boolean outside = to < item.from() || to >= item.from() + item.length();
      if (outside && bounds[to] == bounds[from] && values[to] >= 0 && bounds[to] > values[to]) {
        long moved = Math.min(left, bounds[to] - values[to]);
        values[to] += moved;
        left -= moved;
      }
    }
    if (left > 0) {
      return false;
    }
    return tryIt(
        without(values, item.from(), item.length()), without(bounds, item.from(), item.length()));
  }

  /**
   * Puts the items of each list, map or stateful test in order, the one whose choices are lowest
   * first: {@code [300, 100, 200]} to {@code [100, 200, 300]} in one run, however far each has to
   * move. Where the order is part of what fails, each two side by side are tried alone instead. So
   * are a record's fields and a property's draws: two names swap whole (decision 176).
   */
  private boolean sortItems() {
    boolean progress = eachSpan(parent -> sort(parent, ITEMS) || sort(parent, FIELDS));
    progress |= sort(TOP, DRAWS);
    return progress;
  }

  private boolean sort(int parent, Set<Spans.Label> kinds) {
    var items = itemsIn(parent, kinds);
    var sorted = new ArrayList<>(items);
    sorted.sort(this::compare);
    if (sorted.equals(items)) {
      return false;
    }
    if (arrange(items, sorted)) {
      return true;
    }
    boolean progress = false;
    for (int at = 0; at + 1 < items.size(); at++) {
      if (compare(items.get(at), items.get(at + 1)) > 0) {
        var swapped = new ArrayList<>(items);
        Collections.swap(swapped, at, at + 1);
        progress |= arrange(items, swapped);
        items = itemsIn(parent, kinds);
      }
    }
    return progress;
  }

  /** Which of two items is simpler, by their choices in turn. */
  private int compare(Item a, Item b) {
    return Arrays.compareUnsigned(
        best, a.from(), a.from() + a.length(), best, b.from(), b.from() + b.length());
  }

  /**
   * The spans of these {@code kinds} drawn straight inside the {@code parent} span, each without
   * the flag that starts it: a list's first items may have none, where it has a least size, so
   * flags stay where they are.
   */
  private List<Item> itemsIn(int parent, Set<Spans.Label> kinds) {
    var items = new ArrayList<Item>();
    var spans = current.spans();
    for (int span = parent + 1; span < spans.size(); span++) {
      if (spans.parent(span) == parent && kinds.contains(spans.label(span))) {
        int from = spans.from(span);
        boolean flagged = ITEMS.contains(spans.label(span)) && spans.length(span) > 1;
        int flag = flagged && bounds[from] == 1 && best[from] == 1 ? 1 : 0;
        items.add(new Item(from + flag, spans.length(span) - flag));
      }
    }
    return items;
  }

  /**
   * The best with {@code items} in the order {@code arranged}, what's between them left in place.
   */
  private boolean arrange(List<Item> items, List<Item> arranged) {
    var values = best.clone();
    var typed = bounds.clone();
    int to = items.get(0).from();
    for (int at = 0; at < items.size(); at++) {
      var item = arranged.get(at);
      System.arraycopy(best, item.from(), values, to, item.length());
      System.arraycopy(bounds, item.from(), typed, to, item.length());
      to += item.length();
      if (at + 1 < items.size()) {
        int between = items.get(at).from() + items.get(at).length();
        int length = items.get(at + 1).from() - between;
        System.arraycopy(best, between, values, to, length);
        System.arraycopy(bounds, between, typed, to, length);
        to += length;
      }
    }
    return tryIt(values, typed);
  }

  /**
   * Tries each choice divided by 8, then 7, down to 3, the lowest first, keeping the first that
   * fails: a year failing every 400th shrinks from 2800 to 400, which halving can't reach from an
   * odd multiple, and a binary search only by passing every value between (decision 182).
   */
  private boolean divideEach() {
    boolean progress = false;
    for (int at = 0; at < best.length; at++) {
      progress |= divide(at);
    }
    return progress;
  }

  private boolean divide(int at) {
    long value = best[at];
    for (long divisor = MOST_DIVIDED; divisor >= LEAST_DIVIDED; divisor--) {
      long lower = Long.divideUnsigned(value, divisor);
      if (lower != 0 && tryAt(at, lower)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Tries each choice at 1, then 2, up to 63, below its own, keeping the first that fails: a
   * failure only a few values cause, as a date's month ends {@code plusMonths} clamps, lies past
   * the passing values around it, where a binary search lands on the first failing value whose
   * neighbour below passes (decision 182).
   */
  private boolean scanEachUp() {
    boolean progress = false;
    for (int at = 0; at < best.length; at++) {
      progress |= scanUp(at);
    }
    return progress;
  }

  private boolean scanUp(int at) {
    long value = best[at];
    for (long lower = 1; lower < SCANNED && Long.compareUnsigned(lower, value) < 0; lower++) {
      if (tryAt(at, lower)) {
        return true;
      }
    }
    return false;
  }

  private boolean stepEachDown() {
    boolean progress = false;
    for (int at = 0; at < best.length && runs < budget; at++) {
      progress |= stepDown(at);
    }
    return progress;
  }

  private boolean deleteSpans() {
    boolean progress = false;
    for (int span : SPANS) {
      for (int at = 0; at + span <= best.length && runs < budget; ) {
        if (tryIt(without(best, at, span), without(bounds, at, span))) {
          progress = true;
        } else {
          at++;
        }
      }
    }
    return progress;
  }

  /**
   * Deletes each draw's span longer than the longest run {@link #deleteSpans} tries, outermost
   * first, as the draws' spans say: a record or a step of more than 8 choices goes in one deletion
   * (decision 108).
   */
  private boolean deleteLongSpans() {
    boolean progress = false;
    for (int span = 0; span < current.spans().size() && runs < budget; span++) {
      var spans = current.spans();
      int from = spans.from(span);
      int length = spans.length(span);
      if (length > SPANS[0]
          && from + length <= best.length
          && tryIt(without(best, from, length), without(bounds, from, length))) {
        progress = true;
        // the spans are the candidate's now: the one at this place is the next to try
        span--;
      }
    }
    return progress;
  }

  /**
   * Sets each draw's span longer than the longest run {@link #zeroSpans} tries to 0, outermost
   * first: a value of more than 8 choices made its simplest at once (decision 108).
   */
  private boolean zeroLongSpans() {
    return eachSpan(this::zeroLongSpan);
  }

  private boolean zeroLongSpan(int span) {
    int from = current.spans().from(span);
    int to = Math.min(current.spans().to(span), best.length);
    if (to - from <= SPANS[0] || zero(from, to)) {
      return false;
    }
    var candidate = best.clone();
    Arrays.fill(candidate, from, to, 0);
    return tryIt(candidate);
  }

  /** Whether the choices from {@code from} to {@code to} are all 0. */
  private boolean zero(int from, int to) {
    for (int at = from; at < to; at++) {
      if (best[at] != 0) {
        return false;
      }
    }
    return true;
  }

  private boolean zeroSpans() {
    boolean progress = false;
    for (int span : SPANS) {
      for (int at = 0; at + span <= best.length && runs < budget; at++) {
        boolean zero = true;
        for (int i = at; i < at + span; i++) {
          zero &= best[i] == 0;
        }
        if (zero) {
          continue;
        }
        var candidate = best.clone();
        Arrays.fill(candidate, at, at + span, 0);
        progress |= tryIt(candidate);
      }
    }
    return progress;
  }

  private boolean lowerEach() {
    boolean progress = false;
    for (int at = 0; at < best.length && runs < budget; at++) {
      long value = best[at];
      if (value == 0 || tryAt(at, 0)) {
        progress |= value != 0;
        continue;
      }
      // 0 passes and value fails: find the least failing value between them
      int index = at;
      progress |= halve(value, mid -> tryAt(index, mid));
      progress |= shiftDown(at);
    }
    return progress;
  }

  /**
   * Tries the few values just below the choice at {@code at}, then halves again from one that
   * fails. A binary search reads a value its draw rejected, a filter's or an assumption's, as a
   * pass, so under {@code filter(n -> n % 2 == 0)} it stops at {@code 150} when {@code 102} fails
   * too: the rejected neighbours hide the failing ones from it.
   */
  private boolean stepDown(int at) {
    boolean progress = false;
    boolean stepped = true;
    while (stepped && at < best.length && runs < budget) {
      stepped = false;
      long value = best[at];
      for (long step = 1; step <= STEPS && Long.compareUnsigned(step, value) <= 0; step++) {
        if (runs >= budget) {
          break;
        }
        if (tryAt(at, value - step)) {
          stepped = true;
          progress = true;
          int index = at;
          halve(best[at], mid -> tryAt(index, mid));
          break;
        }
      }
    }
    return progress;
  }

  /**
   * Halves the choice at {@code at} again and again, keeping each half that still fails: where a
   * failure comes and goes between 0 and the choice, a binary search stops at the first pass in its
   * path, and a value a power of two below can fail again.
   */
  private boolean shiftDown(int at) {
    boolean progress = false;
    boolean shifted = true;
    while (shifted && at < best.length && runs < budget) {
      shifted = false;
      long value = best[at];
      for (int bits = 1; bits < Long.SIZE && (value >>> bits) != 0 && runs < budget; bits++) {
        if (tryAt(at, value >>> bits)) {
          shifted = true;
          progress = true;
          break;
        }
      }
      if (shifted) {
        int index = at;
        halve(best[at], mid -> tryAt(index, mid));
      }
    }
    return progress;
  }

  /**
   * Each run of full 64-bit choices, two or more, lowered as one number: by halving, then among the
   * numbers of its parity, then by stepping down a few, each step halved again (decision 215). A
   * wide value's choices are its index's 64 bits, most significant first, so going below a multiple
   * of 2^64 lowers one choice and raises the next.
   */
  private boolean lowerWideEach() {
    boolean progress = false;
    for (int at = 0; at + 1 < best.length && runs < budget; at++) {
      if (bounds[at] != -1L || bounds[at + 1] != -1L) {
        continue;
      }
      int end = at + 1;
      while (end + 1 < best.length && bounds[end + 1] == -1L) {
        end++;
      }
      progress |= lowerWide(at, end - at + 1);
    }
    return progress;
  }

  private boolean lowerWide(int at, int count) {
    var value = wide(at, count);
    if (value.signum() == 0 || tryWide(at, count, BigInteger.ZERO)) {
      return value.signum() != 0;
    }
    var least = value;
    for (var lower = value; lower != null; lower = steppedDown(at, count, least)) {
      least = halvedAlike(at, count, halved(at, count, lower));
    }
    return least.compareTo(value) < 0;
  }

  /** Between 0, which passes, and {@code value}, which fails: the least that halving finds. */
  private BigInteger halved(int at, int count, BigInteger value) {
    return leastWide(value, mid -> tryWide(at, count, mid));
  }

  /**
   * {@link #halved} among the odd numbers alone where {@code value} is odd, the even where it's
   * even: a whole number's choices step between the signs, so half of a positive number's midpoints
   * are negative ones, which pass, and the search goes up where it should go down.
   */
  private BigInteger halvedAlike(int at, int count, BigInteger value) {
    var parity = value.and(BigInteger.ONE);
    if (parity.signum() != 0 && tryWide(at, count, BigInteger.ONE)) {
      return BigInteger.ONE;
    }
    var half = value.shiftRight(1);
    return leastWide(half, mid -> tryWide(at, count, mid.shiftLeft(1).or(parity)))
        .shiftLeft(1)
        .or(parity);
  }

  /** The first number a step or a few below {@code value} that still fails, if one does. */
  private @Nullable BigInteger steppedDown(int at, int count, BigInteger value) {
    long most = value.min(BigInteger.valueOf(STEPS)).longValue();
    for (long step = 1; step <= most; step++) {
      var lower = value.subtract(BigInteger.valueOf(step));
      if (tryWide(at, count, lower)) {
        return lower;
      }
    }
    return null;
  }

  /**
   * The least number a binary search between 0 and {@code value} finds that {@code fails}. Once the
   * budget is spent {@link #tryIt(long[])} runs nothing, so the search ends where it was.
   */
  private BigInteger leastWide(BigInteger value, Predicate<BigInteger> fails) {
    var low = BigInteger.ZERO;
    var high = value;
    while (high.subtract(low).compareTo(BigInteger.ONE) > 0) {
      var mid = low.add(high).shiftRight(1);
      if (fails.test(mid)) {
        high = mid;
      } else {
        low = mid;
      }
    }
    return high;
  }

  /** The {@code count} choices from {@code at} as one number, the first the most significant. */
  private BigInteger wide(int at, int count) {
    var value = BigInteger.ZERO;
    for (int i = at; i < at + count && i < best.length; i++) {
      value = value.shiftLeft(64).or(new BigInteger(Long.toUnsignedString(best[i])));
    }
    return value;
  }

  /** The best with the {@code count} choices from {@code at} written as {@code value}. */
  private boolean tryWide(int at, int count, BigInteger value) {
    if (at + count > best.length) {
      return false;
    }
    var candidate = best.clone();
    var rest = value;
    for (int i = at + count - 1; i >= at; i--) {
      candidate[i] = rest.longValue();
      rest = rest.shiftRight(64);
    }
    return tryIt(candidate);
  }

  /** Lowers two equal choices at once: alone, either change can make {@code [x, x]} pass. */
  private boolean lowerTogether() {
    boolean progress = false;
    for (int i = 0; i < best.length && runs < budget; i++) {
      for (int j = i + 1; j < best.length && runs < budget; j++) {
        long value = best[i];
        if (value == 0 || best[j] != value || bounds[j] != bounds[i]) {
          continue;
        }
        int first = i;
        int second = j;
        progress |= tryPair(i, j, 0) || halve(value, mid -> tryPair(first, second, mid));
      }
    }
    return progress;
  }

  /**
   * Between 0, which passes, and {@code value}, which fails: halves the gap until it finds the
   * least value {@code fails} says still fails, each one it tries counted as a run.
   */
  private boolean halve(long value, LongPredicate fails) {
    boolean progress = false;
    long low = 0;
    long high = value;
    while (Long.compareUnsigned(high - low, 1) > 0 && runs < budget) {
      long mid = low + ((high - low) >>> 1);
      if (fails.test(mid)) {
        high = mid;
        progress = true;
      } else {
        low = mid;
      }
    }
    return progress;
  }

  private boolean swapCloser() {
    boolean progress = false;
    for (int i = 0; i < best.length && runs < budget; i++) {
      for (int j = i + 1; j < Math.min(best.length, i + 9) && runs < budget; j++) {
        if (bounds[i] == bounds[j] && Long.compareUnsigned(best[i], best[j]) > 0) {
          var candidate = best.clone();
          candidate[i] = best[j];
          candidate[j] = best[i];
          progress |= tryIt(candidate);
        }
      }
    }
    return progress;
  }

  private boolean tryPair(int i, int j, long value) {
    if (j >= best.length) {
      return false;
    }
    var candidate = best.clone();
    candidate[i] = value;
    candidate[j] = value;
    return tryIt(candidate);
  }

  private boolean tryAt(int at, long value) {
    if (at >= best.length) {
      return false;
    }
    var candidate = best.clone();
    candidate[at] = value;
    return tryIt(candidate);
  }

  /**
   * Lowers each choice a filter drew by a binary search whose every candidate carries the attempts
   * ahead: a value the filter rejects reads as a pass to the other passes, so under a filter that
   * keeps few, they stop where the values below are rejected (decision 183).
   */
  private boolean lowerFilteredEach() {
    boolean progress = false;
    for (int at = 0; at < best.length; at++) {
      long value = best[at];
      int index = at;
      // a 0, or a spent budget, halves nothing
      if (current.spans().innermost(at, ATTEMPTS) != -1) {
        progress |= halve(value, mid -> tryAhead(index, mid));
      }
    }
    return progress;
  }

  private static final Set<Spans.Label> ATTEMPTS = EnumSet.of(Spans.Label.ATTEMPT);

  /** The choice at {@code at}, which a filter's attempt holds, lowered with the attempts ahead. */
  private boolean tryAhead(int at, long value) {
    // the choices up to it are the same, so the attempt that held it still does
    return tryAhead(FilterAttempts.ahead(current, at, value));
  }

  /**
   * Runs a choice a filter drew, lowered, with the filter's attempt drawn again after it at each
   * value above, up to 99 and below its own: where the filter rejects the lowered value, it draws
   * the next one up, so one run finds the least value at or above it the filter keeps. That value
   * is then tried alone in the lowered one's place, unless the run passed with nothing drawn past
   * the attempt that kept it, which the value alone would draw the same (decision 183).
   */
  private boolean tryAhead(FilterAttempts.Ahead ahead) {
    var ran = runIt(ahead.values(), ahead.bounds());
    var drawn = ran == null ? null : ran.drawn();
    if (ran == null || ran.taken() || drawn == null) {
      // taken, or not run, or a pass by a test that doesn't say what it drew
      return ran != null && ran.taken();
    }
    int kept = ahead.kept(drawn);
    // what the filter kept, alone in the lowered value's place, unless that passed as it is
    return kept >= 0
        && (ran.failed() || ahead.readPast(drawn, kept))
        && tryAt(ahead.at(), ahead.lowered() + kept);
  }

  private boolean tryIt(long[] candidate) {
    return tryIt(candidate, bounds);
  }

  /**
   * Whether {@code candidate}, typed by {@code typed}, fails, smaller than the best so far: then
   * what it drew, typed by the draws that read it, is the best. One tried before isn't run again,
   * and none is once the budget is spent, so a pass needn't ask.
   */
  private boolean tryIt(long[] candidate, long[] typed) {
    var ran = runIt(candidate, typed);
    return ran != null && ran.taken();
  }

  /** A candidate run: whether it became the best, what it drew, if known, and whether it failed. */
  private record Outcome(boolean taken, @Nullable TypedChoices drawn, boolean failed) {}

  /**
   * Runs {@code candidate}, the best from now if it fails and is simpler; null where it ran before
   * or the budget is spent.
   */
  private @Nullable Outcome runIt(long[] candidate, long[] typed) {
    var choices = TypedChoices.of(candidate, typed);
    if (runs >= budget || !tried.add(choices)) {
      return null;
    }
    runs++;
    var ran = test.run(choices);
    var drawn = ran.drawn();
    if (ran.failed() && drawn != null && simpler(drawn, current)) {
      current = drawn;
      best = current.values();
      bounds = current.bounds();
      steps++;
      return new Outcome(true, drawn, true);
    }
    return new Outcome(false, drawn, ran.failed());
  }

  /** {@code from} less the {@code span} places from {@code at}. */
  private static long[] without(long[] from, int at, int span) {
    var out = new long[from.length - span];
    System.arraycopy(from, 0, out, 0, at);
    System.arraycopy(from, at + span, out, at, from.length - at - span);
    return out;
  }

  /**
   * Fewer characters past printable ASCII, then shortlex: everyday characters win before the number
   * of choices, so {@code "aaaaaa"} is simpler than {@code "aa𐀀𐀀"}. Each is ordered by its plain
   * choices, an edge by the choices its domain's plain path draws it from, so the smallest value
   * wins however it was found; between the same values drawn two ways, the one with no edge, then
   * shortlex.
   */
  public static boolean simpler(TypedChoices a, TypedChoices b) {
    int byValue = order(a.plain(), b.plain());
    if (byValue != 0) {
      return byValue < 0;
    }
    if (a.edged() != b.edged()) {
      return !a.edged();
    }
    return order(a, b) < 0;
  }

  /** Fewer characters past printable ASCII, then shortlex. */
  private static int order(TypedChoices a, TypedChoices b) {
    int unusualA = Characters.unusual(a.values(), a.bounds());
    int unusualB = Characters.unusual(b.values(), b.bounds());
    return unusualA != unusualB ? Integer.compare(unusualA, unusualB) : a.shortlex(b);
  }
}
