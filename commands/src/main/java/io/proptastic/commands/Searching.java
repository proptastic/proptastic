package io.proptastic.commands;

import java.time.Duration;
import java.util.Optional;

/**
 * fuzz's second line, after the one that says which search it runs, as proptastic-rs's {@code
 * fuzz/opening.rs} says it: how many of the properties it searches, and what ends each one's
 * search, {@code fuzz: searching 6 of 214 properties, 5m each}. A pattern or a {@code --skip}
 * chooses properties nobody listed, so the count is how a person sees that it chose what they
 * meant.
 *
 * <p>Each worker has the whole of {@code --for} for the properties dealt to it, so with more than
 * one the shares can differ, {@code 15m to 30m each}. A plugin's build runs one round, each
 * property for its share of it. A share is what a property starts with: one that ends early leaves
 * its time to the others.
 *
 * @param count how many properties it searches
 * @param known how many it chose them from
 * @param budget the time they share, if there's a limit
 * @param tries {@code --tries}
 * @param workers how many workers they're dealt to: one, for a round
 */
record Searching(
    int count, int known, Optional<Duration> budget, Optional<Long> tries, int workers) {
  /** No search is given less than this. */
  private static final Duration LEAST = Duration.ofMillis(100);

  /** What {@code plan}'s coverage-guided search says, by {@code workers} workers. */
  static Searching guided(Fuzz.Plan plan, int workers) {
    return new Searching(plan.chosen().size(), plan.known(), plan.budget(), plan.tries(), workers);
  }

  /** What {@code plan}'s round of the build says: it's timed unless a count alone ends it. */
  static Searching round(Fuzz.Plan plan) {
    var time = plan.counted() ? Optional.<Duration>empty() : Optional.of(Rounds.round(plan));
    return new Searching(plan.chosen().size(), plan.known(), time, plan.tries(), 1);
  }

  /** The line. */
  String line() {
    return "fuzz: searching " + chosen() + ", " + ends();
  }

  /** {@code 6 of 214 properties}, {@code all 214 properties}, or {@code 1 property}. */
  private String chosen() {
    if (count == known) {
      return known == 1 ? "1 property" : "all " + Text.thousands(known) + " properties";
    }
    return Text.thousands(count) + " of " + Text.thousands(known) + " properties";
  }

  /** What ends each search. */
  private String ends() {
    var counted = tries.map(limit -> Text.counted(limit, "try", "tries"));
    if (budget.isPresent()) {
      var time = shares(budget.get());
      return counted
          .map(limit -> each(limit + " or " + time) + ", whichever ends first")
          .orElseGet(() -> count == 1 ? "for " + time : each(time));
    }
    var turns = count > workers ? "in turn, " : "";
    return counted.map(this::each).orElse(turns + "until the first counterexample or Ctrl-C");
  }

  private String each(String limit) {
    return count == 1 ? limit : limit + " each";
  }

  /** {@code 5m}, or {@code 15m to 30m} where some workers have one more property than others. */
  private String shares(Duration time) {
    var least = share(time, (count + workers - 1) / workers);
    var most = share(time, count / workers);
    return least.equals(most) ? least : least + " to " + most;
  }

  /** {@code time} shared {@code among} properties, as a person says it: {@code 5m}, {@code 5s}. */
  private static String share(Duration time, int among) {
    var share = time.dividedBy(Math.max(1, among));
    return Live.elapsed(share.compareTo(LEAST) < 0 ? LEAST : share).replace(".0s", "s");
  }
}
