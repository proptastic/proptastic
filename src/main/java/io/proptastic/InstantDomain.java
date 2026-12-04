package io.proptastic;

import io.proptastic.core.Show;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.jspecify.annotations.Nullable;

/**
 * Moments, {@code Instant}s: a date and a time in UTC, as {@code dateTimes()} draws them, in the
 * same window, so a counterexample shrinks toward 2001-01-01T00:00:00Z, or the bound nearest it
 * (decision 81).
 */
public final class InstantDomain extends Domain<Instant> {
  private final String said;
  private final DateTimeDomain utc;

  private InstantDomain(String said, DateTimeDomain utc) {
    this.said = said;
    this.utc = utc;
  }

  /** Every instant in the dates' window. */
  static InstantDomain all() {
    return new InstantDomain("instants()", DateTimeDomain.all());
  }

  /** {@code instant} or later. */
  public InstantDomain atLeast(Instant instant) {
    return new InstantDomain(word("atLeast", instant), utc.atLeast(local(instant)));
  }

  /** {@code instant} or sooner. */
  public InstantDomain atMost(Instant instant) {
    return new InstantDomain(word("atMost", instant), utc.atMost(local(instant)));
  }

  /** Later than {@code instant}. */
  public InstantDomain greaterThan(Instant instant) {
    return new InstantDomain(word("greaterThan", instant), utc.greaterThan(local(instant)));
  }

  /** Sooner than {@code instant}. */
  public InstantDomain lessThan(Instant instant) {
    return new InstantDomain(word("lessThan", instant), utc.lessThan(local(instant)));
  }

  /** Only instants a whole number of {@code step}s from midnight UTC; the step divides a day. */
  public InstantDomain every(Duration step) {
    return new InstantDomain(
        said + ".every(" + Show.source(step).orElseThrow() + ")", utc.every(step));
  }

  private static LocalDateTime local(Instant instant) {
    return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
  }

  private String word(String word, Instant instant) {
    return said + "." + word + "(" + Show.source(instant).orElseThrow() + ")";
  }

  @Override
  String shape() {
    return "instants:" + utc.shape();
  }

  @Override
  Instant drawFrom(Source source) {
    return utc.drawFrom(source).toInstant(ZoneOffset.UTC);
  }

  @Override
  long @Nullable [] plainChoices(Instant instant) {
    return utc.plainChoices(local(instant));
  }
}
