package io.proptastic.core;

import java.util.HashSet;
import java.util.Set;
import java.util.function.LongPredicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * What each stage that shrinking goes to once its passes are stuck keeps: the best so far, what it
 * has tried, and what that cost.
 */
abstract class Stage {
  private final Shrinker.Test test;
  private final int budget;
  private final Set<Object> tried;

  /** The best so far, with each draw's span. */
  protected TypedChoices current;

  private int runs;
  private int steps;

  protected Stage(Shrinker.Test test, TypedChoices start, int budget) {
    this(test, start, budget, new HashSet<>());
  }

  /** A stage that runs nothing in {@code tried}, and adds to it all it runs. */
  protected Stage(Shrinker.Test test, TypedChoices start, int budget, Set<Object> tried) {
    this.test = test;
    this.current = start;
    this.budget = budget;
    this.tried = tried;
  }

  /** The best, and what it cost. */
  protected Shrinker.Result found() {
    return new Shrinker.Result(current, steps, runs);
  }

  /**
   * Between 0, which fails, and {@code most}, which passes: the least that {@code fails} says still
   * fails, each one it tries counted as a run.
   */
  protected boolean halve(long most, LongPredicate fails) {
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

  /**
   * Whether {@code candidate} fails and is simpler than the best: then what it drew is the best.
   * One tried before isn't run again, nor any once the budget is spent.
   */
  protected boolean tryIt(TypedChoices candidate) {
    var choices = TypedChoices.of(candidate.values(), candidate.bounds());
    return tryIt(choices, () -> test.run(choices));
  }

  /** Whether the tree {@code candidate} fails and is simpler, as {@link #tryIt(TypedChoices)}. */
  private boolean tryIt(Branches candidate) {
    return tryIt(candidate, () -> test.run(candidate));
  }

  /** The first of {@code candidates} that fails and is simpler made the best, if one is. */
  protected void firstTree(Stream<Branches> candidates) {
    var each = candidates.iterator();
    boolean found = false;
    while (!found && each.hasNext()) {
      found = tryIt(each.next());
    }
  }

  private boolean tryIt(Object candidate, Supplier<Shrinker.Ran> run) {
    if (runs >= budget || !tried.add(candidate)) {
      return false;
    }
    runs++;
    var ran = run.get();
    var drawn = ran.drawn();
    if (ran.failed() && drawn != null && Shrinker.simpler(drawn, current)) {
      current = drawn;
      steps++;
      return true;
    }
    return false;
  }
}
