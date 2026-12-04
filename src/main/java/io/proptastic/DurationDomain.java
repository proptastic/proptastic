package io.proptastic;

import io.proptastic.core.Show;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Signed lengths of time, {@code Duration}s, between any two instants of the dates' window unless
 * bounded: whole seconds most tries, a fraction of a second one try in 8, and about one try in five
 * an edge, zero, a nanosecond, a second, 23 hours, a day or 25 hours, either way. A counterexample
 * shrinks toward zero, or the bound nearest it (decision 81).
 */
public final class DurationDomain extends Domain<Duration> {
  /** The longest an unbounded duration is: the window's length, less a nanosecond. */
  static final Duration LONGEST = Duration.ofDays(73_414).minusNanos(1);

  private static final List<Duration> EDGES =
      List.of(
          Duration.ZERO,
          Duration.ofNanos(1),
          Duration.ofSeconds(1),
          Duration.ofHours(23),
          Duration.ofDays(1),
          Duration.ofHours(25));

  private final String said;
  private final Duration low;
  private final Duration high;
  private final Fractional lengths;
  private final List<Duration> edges;

  private DurationDomain(String said, Duration low, Duration high) {
    if (low.compareTo(high) > 0) {
      throw TimeBounds.empty(said, low, high);
    }
    this.said = said;
    this.low = low;
    this.high = high;
    this.lengths = new Fractional(parts(low), parts(high), false);
    this.edges = edges(low, high);
  }

  private static long[] parts(Duration length) {
    return new long[] {length.getSeconds(), length.getNano()};
  }

  /** The edges within {@code [low, high]}, each either way, the shortest first. */
  private static List<Duration> edges(Duration low, Duration high) {
    var within = new ArrayList<Duration>();
    for (var edge : EDGES) {
      for (var signed : List.of(edge, edge.negated())) {
        if (!within.contains(signed) && signed.compareTo(low) >= 0 && signed.compareTo(high) <= 0) {
          within.add(signed);
        }
      }
    }
    within.sort(Comparator.comparing(Duration::abs));
    return List.copyOf(within);
  }

  static DurationDomain all() {
    return new DurationDomain("durations()", LONGEST.negated(), LONGEST);
  }

  /** {@code length} or longer. */
  public DurationDomain atLeast(Duration length) {
    return new DurationDomain(word("atLeast", length), length, high);
  }

  /** {@code length} or shorter. */
  public DurationDomain atMost(Duration length) {
    return new DurationDomain(word("atMost", length), low, length);
  }

  /** Longer than {@code length}. */
  public DurationDomain greaterThan(Duration length) {
    return new DurationDomain(word("greaterThan", length), length.plusNanos(1), high);
  }

  /** Shorter than {@code length}. */
  public DurationDomain lessThan(Duration length) {
    return new DurationDomain(word("lessThan", length), low, length.minusNanos(1));
  }

  private String word(String word, Duration length) {
    return said + "." + word + "(" + Show.source(length).orElseThrow() + ")";
  }

  /** Whether there's an edge, then the length's seconds and any fraction. */
  @Override
  long @Nullable [] plainChoices(Duration length) {
    var parts = lengths.choicesOf(length.getSeconds(), length.getNano());
    return parts == null || edges.isEmpty() ? parts : then(new long[] {0}, parts);
  }

  @Override
  String shape() {
    return "durations[" + low + "," + high + "]";
  }

  @Override
  Duration drawFrom(Source source) {
    int mark = source.mark();
    if (!edges.isEmpty() && source.edge(DateDomain.EDGE_SHARE)) {
      return edge(source, mark, edges.get((int) source.even(edges.size() - 1L)));
    }
    var drawn = lengths.draw(source);
    return Duration.ofSeconds(drawn[0], drawn[1]);
  }
}
