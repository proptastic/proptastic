package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.serials.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Dates or date-times as serial numbers in one {@link Serial} system (decision 85): each drawn
 * value, edges and all, converted, so a counterexample shrinks with the date, to the anchor's
 * serial, 36,892.0 in Excel 1900 and OLE Automation and 35,430.0 in Excel 1904. One more class of
 * edges joins the calendar's, drawn about as often as one of them: the serials no real date gives,
 * and, for date-times, the times whose fraction of a day is 0, 0.5, a millisecond, or under half a
 * millisecond before 1, which rounding to milliseconds carries into the next day.
 */
final class SerialDomain extends Domain<Double> {
  /** How often a serial edge is drawn: about as often as one calendar class is. */
  static final double SHARE = DateDomain.EDGE_SHARE / 8;

  /** Times of day whose fractions are edges: 0, 0.5, a millisecond, and just before 1. */
  private static final List<LocalTime> TIMES =
      List.of(
          LocalTime.MIDNIGHT,
          LocalTime.NOON,
          LocalTime.of(0, 0, 0, 1_000_000),
          LocalTime.of(23, 59, 59, 999_600_000));

  private final String shape;
  private final Domain<LocalDateTime> values;
  private final Serial system;
  private final List<Double> serials;
  private final boolean times;

  SerialDomain(Domain<LocalDateTime> values, Serial system, LocalDate[] range, boolean times) {
    this.shape = "inSerials(" + values.shape() + "," + system + ")";
    this.values = values;
    this.system = system;
    this.serials = Serials.edges(system, range, times);
    this.times = times;
  }

  /**
   * The range a date domain from {@code min} to {@code max} takes in {@code system}: refused where
   * a bound said is outside what the system holds; a lower end left unsaid moves up to its first.
   */
  static LocalDate[] range(String said, LocalDate[] dates, boolean lowSaid, Serial system) {
    var first = Serials.first(system);
    if (dates[1].isAfter(Serials.LAST) || (lowSaid && dates[0].isBefore(first))) {
      throw new IllegalArgumentException(
          Plain.format(
              "proptastic: %s.inSerials(Serial.%s) draws dates from %s to %s, which %s holds; bound them within it",
              said, system, first, Serials.LAST, system));
    }
    return new LocalDate[] {dates[0].isBefore(first) ? first : dates[0], dates[1]};
  }

  @Override
  String shape() {
    return shape;
  }

  /**
   * The value first, then whether to put an edge in its place: so an edge's choices are the value's
   * and more, never fewer, and a counterexample shrinks to the anchor's serial, not to the edge a
   * shorter path reached first.
   */
  @Override
  Double drawFrom(Source source) {
    int mark = source.mark();
    var value = values.drawFrom(source);
    if (edges() > 0 && source.edge(SHARE)) {
      var pick = (int) source.even(edges() - 1L);
      if (pick < serials.size()) {
        return edge(source, mark, serials.get(pick));
      }
      var at = value.toLocalDate().atTime(TIMES.get(pick - serials.size()));
      return edge(source, mark, Serials.of(at, system));
    }
    return Serials.of(value, system);
  }

  private int edges() {
    return serials.size() + (times ? TIMES.size() : 0);
  }

  /** The date-time's choices, where a real one has the serial, then no edge. */
  @Override
  long @Nullable [] plainChoices(Double serial) {
    var at = Serials.at(serial, system);
    var plain = at == null ? null : values.plainChoices(at);
    return plain == null || edges() == 0 ? plain : then(plain, 0);
  }
}
