package io.proptastic;

import org.jspecify.annotations.Nullable;

/// Which steps a run picks from: in three runs of four, all of them; in the fourth, each kept or
/// left out as a coin falls, so some runs are all deposits and fill what an even mix never does. It
/// only leans where a random draw lands, and the choice is recorded the same either way, so
/// replays, shrinking and saved choices are as they'd be without it.
final class Swarm {
  /// How often a run leaves steps out: a bug that needs every step then takes at most a third more
  /// runs, and one that needs a step many times over far fewer.
  private static final double LEAVES_OUT = 1.0 / 4;

  private final Source source;

  /// Whether the run being drawn leaves any out.
  private boolean on;

  /// The steps the run keeps, by name, once its first is picked.
  private boolean @Nullable [] named;

  /// The cases the run keeps of steps given as values, once its first is picked.
  private boolean @Nullable [] cases;

  /// Whether the next pick among several cases is a step's.
  private boolean nextIsStep;

  Swarm(Source source) {
    this.source = source;
  }

  /// Starts a run: at random, one in four leaves some steps out.
  void start() {
    on = source.lean(LEAVES_OUT, 1) == 0;
    named = null;
    cases = null;
    nextIsStep = false;
  }

  /// Which of `count` steps comes next, each the run keeps as likely.
  int step(int count) {
    if (on) {
      named = named == null ? kept(count) : named;
      var place = among(named, at -> 1);
      if (place >= 0) {
        source.write(place);
        return (int) source.choice(count - 1L);
      }
    }
    return (int) source.even(count - 1L);
  }

  /// Says the value drawn next is a step, of which there are `count`: the first pick among several
  /// cases it makes is of those the run keeps.
  void stepIsNext(int count) {
    nextIsStep = on && count > 1;
  }

  /// The step is drawn, whether or not it picked among cases.
  void stepIsDrawn() {
    nextIsStep = false;
  }

  /// What each case weighs, by its place.
  @FunctionalInterface
  interface Weights {
    long of(int at);
  }

  /// A pick among `count` cases, in `[0, whole)`, `whole` what they weigh together: by their
  /// weights, and, for a step, among those the run keeps.
  long pick(int count, long whole, Weights weights) {
    if (nextIsStep && count > 1) {
      nextIsStep = false;
      cases = cases == null ? kept(count) : cases;
      // where the cases to pick from differ between steps, the run keeps the first's
      long place = cases.length == count ? among(cases, weights) : -1;
      if (place >= 0) {
        source.write(place);
        return source.choice(whole - 1);
      }
    }
    return source.even(whole - 1);
  }

  /// Which of `count` a run keeps: each as a coin falls, and at least one.
  private boolean[] kept(int count) {
    var kept = new boolean[count];
    boolean any = false;
    for (int at = 0; at < count; at++) {
      kept[at] = source.lean(0.5, 1) == 0;
      any |= kept[at];
    }
    if (!any) {
      kept[Math.max(source.lean(1, count), 0)] = true;
    }
    return kept;
  }

  /// A pick by weight among those `kept`, as its place among them all; -1 where nothing is drawn at
  /// random, as in a replay, or they weigh more than an `int` counts.
  private long among(boolean[] kept, Weights weights) {
    long total = 0;
    for (int at = 0; at < kept.length; at++) {
      total += kept[at] ? weights.of(at) : 0;
    }
    long left = total > Integer.MAX_VALUE ? -1 : source.lean(1, (int) total);
    if (left < 0) {
      return -1;
    }
    long place = 0;
    int at = 0;
    while (!kept[at] || left >= weights.of(at)) {
      left -= kept[at] ? weights.of(at) : 0;
      place += weights.of(at);
      at++;
    }
    return place + left;
  }
}
