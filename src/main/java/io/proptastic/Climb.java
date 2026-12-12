package io.proptastic;

import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.jspecify.annotations.Nullable;

/**
 * The climb toward one label's highest score (decision 177). Each of its tries starts from the best
 * so far, in one of two ways: joined to another good one, the best up to a point, then the other
 * from any point, so what each got right adds up and a list gets longer; or with a few choices
 * changed. The way that has been paying off is taken more often. A change of one choice that scored
 * higher is made again, twice as far, until it stops helping, then half as far until there's
 * nothing left of it.
 */
final class Climb {
  /** How many of the best tries are kept to join to: few, so each is worth joining. */
  private static final int GOOD = 8;

  /** A try that scored: its score and the choices that drew it. */
  private record Scored(double score, TypedChoices drawn) {}

  /** A way to make a try: how many it made, and how many of them scored higher than any before. */
  private static final class Way {
    private int made;
    private int paid;

    /** How often it pays, as if it had once in two tries before any. */
    double odds() {
      return (paid + 1.0) / (made + 2.0);
    }

    void made(boolean higher) {
      made++;
      paid += higher ? 1 : 0;
    }
  }

  /** The best tries, the highest score first, and of one score the first found. */
  private final List<Scored> good = new ArrayList<>();

  private final Way join = new Way();
  private final Way change = new Way();

  /** A change that helped, made again: taken whenever there is one, so its odds say nothing. */
  private final Way again = new Way();

  /** How the try that's running was made; null once its score is known. */
  private @Nullable Way running;

  /** The choice the last change that helped was to, and how far it moved; -1 for none. */
  private int at = -1;

  private long moved;

  /** The highest score so far. */
  double best() {
    return good.get(0).score();
  }

  /** Keeps a try's score, and learns from it if it's the one this climb made. */
  void scored(double score, TypedChoices drawn) {
    settle(!good.isEmpty() && score > best());
    int place = 0;
    while (place < good.size() && good.get(place).score() >= score) {
      place++;
    }
    good.add(place, new Scored(score, drawn));
    if (good.size() > GOOD) {
      good.remove(GOOD);
    }
  }

  /** The next try's choices, once a try has scored. */
  TypedChoices next(SplittableRandom random) {
    settle(false); // one that said no score, such as a discarded one, didn't help
    var from = good.get(0).drawn();
    if (from.size() == 0) {
      return from;
    }
    var further = further(from);
    if (further != null) {
      running = again;
      return further;
    }
    if (random.nextDouble() * (join.odds() + change.odds()) < join.odds()) {
      running = join;
      return joined(random, from, good.get(random.nextInt(good.size())).drawn());
    }
    running = change;
    return random.nextBoolean() ? changedOne(random, from) : changedFew(random, from);
  }

  /** Learns whether the try that's running scored higher than any before it. */
  private void settle(boolean higher) {
    if (running == null) {
      return;
    }
    running.made(higher);
    if (higher) {
      moved = running == again && Math.abs(moved) < Long.MAX_VALUE / 2 ? moved * 2 : moved;
    } else {
      moved = running == again ? moved / 2 : 0;
    }
    at = moved == 0 ? -1 : at;
    running = null;
  }

  /** The last change that helped, made again; null if none did or it's at the choice's end. */
  private @Nullable TypedChoices further(TypedChoices from) {
    if (at < 0 || at >= from.size()) {
      return null;
    }
    long value = from.value(at);
    long to = value + moved;
    // choices are unsigned: one that wrapped round moved the other way
    boolean onward = Long.compareUnsigned(to, value) > 0 == moved > 0;
    if (onward && Long.compareUnsigned(to, from.bound(at)) <= 0) {
      return from.with(at, to);
    }
    at = -1;
    return null;
  }

  private static TypedChoices joined(
      SplittableRandom random, TypedChoices from, TypedChoices other) {
    int cut = random.nextInt(from.size() + 1);
    int theirs = random.nextInt(other.size() + 1);
    return TypedChoices.joined(from.slice(0, cut), other.slice(theirs, other.size()));
  }

  private TypedChoices changedOne(SplittableRandom random, TypedChoices from) {
    at = random.nextInt(from.size());
    long to = Mutations.changed(random, from.value(at), from.bound(at));
    moved = to - from.value(at);
    return from.with(at, to);
  }

  /** One to three choices changed, as a score may need two to move at once. */
  private TypedChoices changedFew(SplittableRandom random, TypedChoices from) {
    at = -1;
    moved = 0;
    var next = from;
    for (int change = random.nextInt(3); change >= 0; change--) {
      int place = random.nextInt(next.size());
      next = next.with(place, Mutations.changed(random, next.value(place), next.bound(place)));
    }
    return next;
  }
}
