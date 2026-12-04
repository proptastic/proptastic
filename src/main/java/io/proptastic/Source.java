package io.proptastic;

import io.proptastic.core.Choices;

/**
 * The {@code source} in a named domain, {@code domain(source -> new Trade(source.draw(symbols()),
 * …))}: draws values from other domains, in order, from one try's choices.
 */
public final class Source {
  /** How many values a filter draws before it gives up on the try. */
  static final int FILTER_ATTEMPTS = 100;

  private final Choices choices;

  /** Whether a value drawn so far is in a region zone, whose rules come from the tz database. */
  private boolean regionZones;

  Source(Choices choices) {
    this.choices = choices;
  }

  /** Marks that a value was drawn in a region zone, so a failure names the tzdb version. */
  void drewRegionZone() {
    regionZones = true;
  }

  /** Whether any value drawn from this source was in a region zone (decision 91). */
  boolean drewRegionZones() {
    return regionZones;
  }

  /** A value from {@code domain}. */
  public <T> T draw(Domain<T> domain) {
    return domain.drawFrom(this);
  }

  /**
   * A choice in {@code [0, max]}, {@code max} unsigned, recorded with its bound. Every domain draws
   * through this and {@link #flag}, never from the sequence itself, so each number it reads is
   * typed.
   */
  long choice(long max) {
    return choices.choice(max);
  }

  /**
   * A choice in {@code [0, max]} as {@link #choice(long)} draws it, but at random one of {@code
   * likely} with probability {@code p}: where a domain knows bugs live.
   */
  long choice(long max, long[] likely, double p) {
    return choices.choice(max, likely, p);
  }

  /** A choice in {@code [0, max]}, evenly at random: see {@link Choices#even}. */
  long even(long max) {
    return choices.even(max);
  }

  /** As {@link #even(long)}, but at random one of {@code likely} with probability {@code p}. */
  long even(long max, long[] likely, double p) {
    return choices.even(max, likely, p);
  }

  /** A choice of 0 or 1, recorded with its bound; at random, 1 with probability {@code p}. */
  boolean flag(double p) {
    return choices.flag(p);
  }

  /** A choice in {@code [0, max]} as wide as it needs: see {@link Choices#wide}. */
  java.math.BigInteger wide(java.math.BigInteger max) {
    return choices.wide(max);
  }

  /** Whether to draw an edge value this time: see {@link Choices#edge}. */
  boolean edge(double p) {
    return choices.edge(p);
  }

  /** Thrown to discard a try: an assumption or a filter rejected its input. */
  static final class Rejected extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** What rejected it, as the person wrote it: {@code assume()}, {@code a filter}. */
    final String by;

    Rejected(String by, String why) {
      super(why, null, false, false);
      this.by = by;
    }
  }
}
