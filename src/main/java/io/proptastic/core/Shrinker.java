package io.proptastic.core;

import java.util.Arrays;
import java.util.Optional;
import java.util.function.LongPredicate;

/**
 * Shrinks a failing choice sequence, knowing nothing of the domains that read it. A candidate is
 * kept when the property still fails on it and the choices it actually drew are smaller in shortlex
 * order: fewer, then lower. Passes repeat until none makes progress or the budget is spent:
 *
 * <ol>
 *   <li>delete a span of choices (a list's element goes as its flag and its own choices);
 *   <li>set a span to 0;
 *   <li>lower each choice, to 0 or by binary search;
 *   <li>lower two equal choices together, as {@code [x, x]} needs both to stay equal.
 *   <li>swap two nearby choices when the later is lower, {@code [1, 0]} to {@code [0, 1]}: no
 *       lowering of one choice gets there.
 * </ol>
 */
public final class Shrinker {
  /** Runs the property on a candidate: the choices it drew if it failed, empty if it passed. */
  @FunctionalInterface
  public interface Test {
    Optional<long[]> failing(long[] candidate);
  }

  private static final int[] SPANS = {8, 4, 2, 1};

  private final Test test;
  private final int budget;
  private long[] best;
  private int runs;
  private int steps;

  private Shrinker(Test test, long[] start, int budget) {
    this.test = test;
    this.best = start;
    this.budget = budget;
  }

  /** What shrinking found, and what it cost. */
  // Never compared or hashed, only carried from where it is made to where it is read: equality by
  // the arrays' identity, which the check warns of, is never asked.
  @SuppressWarnings("ArrayRecordComponent")
  public record Result(long[] choices, int steps, int runs) {}

  /** The smallest failing sequence found from {@code start}, within {@code budget} runs. */
  public static Result shrink(long[] start, Test test, int budget) {
    var shrinker = new Shrinker(test, start, budget);
    shrinker.run();
    return new Result(shrinker.best, shrinker.steps, shrinker.runs);
  }

  private void run() {
    boolean progress = true;
    while (progress && runs < budget) {
      // Every pass runs each round, whether or not one before it made progress.
      progress = deleteSpans();
      progress |= zeroSpans();
      progress |= lowerEach();
      progress |= lowerTogether();
      progress |= swapCloser();
    }
  }

  private boolean deleteSpans() {
    boolean progress = false;
    for (int span : SPANS) {
      for (int at = 0; at + span <= best.length && runs < budget; ) {
        var candidate = new long[best.length - span];
        System.arraycopy(best, 0, candidate, 0, at);
        System.arraycopy(best, at + span, candidate, at, best.length - at - span);
        if (tryIt(candidate)) {
          progress = true;
        } else {
          at++;
        }
      }
    }
    return progress;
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
    }
    return progress;
  }

  /** Lowers two equal choices at once: alone, either change can make {@code [x, x]} pass. */
  private boolean lowerTogether() {
    boolean progress = false;
    for (int i = 0; i < best.length && runs < budget; i++) {
      for (int j = i + 1; j < best.length && runs < budget; j++) {
        long value = best[i];
        if (value == 0 || best[j] != value) {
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
        if (Long.compareUnsigned(best[i], best[j]) > 0) {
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

  /** Whether {@code candidate} fails, smaller than the best so far: then it is the best. */
  private boolean tryIt(long[] candidate) {
    runs++;
    var drawn = test.failing(candidate);
    if (drawn.isPresent() && smaller(drawn.get(), best)) {
      best = drawn.get();
      steps++;
      return true;
    }
    return false;
  }

  /** Shortlex: fewer choices, then the first that differs is lower. */
  public static boolean smaller(long[] a, long[] b) {
    if (a.length != b.length) {
      return a.length < b.length;
    }
    for (int i = 0; i < a.length; i++) {
      int order = Long.compareUnsigned(a[i], b[i]);
      if (order != 0) {
        return order < 0;
      }
    }
    return false;
  }
}
