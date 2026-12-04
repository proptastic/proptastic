package io.proptastic;

import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Fixed offsets from UTC, {@code ZoneOffset}s, in whole minutes from -18:00 to +18:00, the same on
 * every machine; about one try in five an offset that isn't a whole hour, or one of the extremes. A
 * counterexample shrinks toward UTC (decision 81).
 */
final class OffsetDomain extends Domain<ZoneOffset> {
  private static final int MOST_MINUTES = 18 * 60;

  /**
   * The edges, nearest UTC first: UTC, half and quarter hours, and the extremes in use and allowed.
   */
  static final List<ZoneOffset> EDGES =
      Stream.of(
              "Z", "+05:30", "+05:45", "-03:30", "-09:30", "+12:45", "+14:00", "-12:00", "+18:00",
              "-18:00")
          .map(ZoneOffset::of)
          .sorted(
              Comparator.comparingInt((ZoneOffset offset) -> Math.abs(offset.getTotalSeconds()))
                  .thenComparingInt(offset -> -offset.getTotalSeconds()))
          .toList();

  private final Whole minutes = new Whole(-MOST_MINUTES, MOST_MINUTES);

  OffsetDomain() {}

  @Override
  String shape() {
    return "offsets";
  }

  @Override
  ZoneOffset drawFrom(Source source) {
    int mark = source.mark();
    if (source.edge(DateDomain.EDGE_SHARE)) {
      return edge(source, mark, EDGES.get((int) source.even(EDGES.size() - 1L)));
    }
    return ZoneOffset.ofTotalSeconds((int) minutes.evenly(source) * 60);
  }

  /** No edge, then the offset's whole minutes. */
  @Override
  long @Nullable [] plainChoices(ZoneOffset offset) {
    int seconds = offset.getTotalSeconds();
    var index = seconds % 60 == 0 ? minutes.indexOf(seconds / 60) : null;
    return index == null ? null : new long[] {0, index};
  }
}
