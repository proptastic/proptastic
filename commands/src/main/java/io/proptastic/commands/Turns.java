package io.proptastic.commands;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * One worker's properties searched in turn, each for its share of the worker's time, as
 * proptastic-rs's {@code fuzz/turns.rs} has it. With an end, {@code --for} or {@code --tries}, a
 * property that fails doesn't end the others' search: what it left of its share goes to those still
 * to search, and, when the last of them ends early, to those searched already that found nothing,
 * so {@code --for} is used in full. Without one, someone is watching, so the first find stops every
 * search, and until then each is searched a minute at a time, round and round.
 */
final class Turns {
  private Turns() {}

  /** The least share worth searching the properties again for, once each has been searched. */
  private static final Duration LEAST = Duration.ofSeconds(1);

  /** What a search came to for its property: whether there's any use in searching it again. */
  enum Went {
    /** It searched for its share, or for its tries, and found nothing: more time may find more. */
    TO_ITS_END,
    /** It ended there: a find, a failure it already had, a hang, or a test it can't search. */
    OVER
  }

  /**
   * How long each of a worker's searches may last.
   *
   * @param left what's left of {@code --for}; none without it
   * @param counted whether {@code --tries} ends each search, so each property is searched once
   */
  record Time(Optional<Duration> left, boolean counted) {
    /** The time each worker of {@code plan} has. */
    static Time of(Fuzz.Plan plan) {
      return new Time(plan.budget(), plan.tries().isPresent());
    }

    /**
     * The next search's share, with {@code waiting} properties still to search, itself among them;
     * none when only the tries end it.
     */
    Optional<Duration> share(int waiting) {
      if (left.isPresent()) {
        return left.map(time -> time.dividedBy(Math.max(1, waiting)));
      }
      return counted ? Optional.empty() : Optional.of(Fuzz.SLICE);
    }

    /**
     * What's left once a search given {@code share} went as {@code went} in {@code took}: a search
     * that ran to its end used its share, and one that ended early only the time it took.
     */
    Time after(Duration share, Went went, Duration took) {
      boolean early = went == Went.OVER && took.compareTo(share) < 0;
      var used = early ? took : share;
      return new Time(
          left.map(time -> time.compareTo(used) < 0 ? Duration.ZERO : time.minus(used)), counted);
    }

    /**
     * Whether the {@code still} properties that found nothing are searched again, each having been
     * searched.
     */
    boolean goesOn(int still) {
      return still > 0
          && !counted
          && share(still).filter(share -> share.compareTo(LEAST) >= 0).isPresent();
    }
  }

  /** Searches one of the properties for its share, no longer than that when it has one. */
  @FunctionalInterface
  interface Search<T> {
    Went search(T job, Optional<Duration> share);
  }

  /**
   * Has {@code search} search each of {@code jobs} in turn, given its share of {@code time}, until
   * the time is spent, none is left to search, or every search is {@code stopping}.
   */
  static <T> void turns(List<T> jobs, Time time, BooleanSupplier stopping, Search<T> search) {
    var waiting = jobs;
    var left = time;
    do {
      var again = new ArrayList<T>();
      for (int at = 0; at < waiting.size(); at++) {
        if (stopping.getAsBoolean()) {
          return;
        }
        var share = left.share(waiting.size() - at);
        long began = System.nanoTime();
        var went = search.search(waiting.get(at), share);
        var took = Duration.ofNanos(System.nanoTime() - began);
        left = left.after(share.orElse(Duration.ZERO), went, took);
        if (went == Went.TO_ITS_END) {
          again.add(waiting.get(at));
        }
      }
      waiting = again;
    } while (left.goesOn(waiting.size()));
  }
}
