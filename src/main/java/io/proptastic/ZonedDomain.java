package io.proptastic;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Date-times placed in zones, {@code dateTimes().inZones(zones)}: a date-time, then a zone, as
 * before (decision 81). In a region zone, about one try in five is an edge instead: one of the
 * zone's transitions in the range, nearest the anchor first, a second, an hour or a day either side
 * of it, found from the zone's rules as the run draws it, not from a list (decision 91). A wall
 * time the zone skips moves later by the gap; one it repeats takes the earlier offset, or, as a
 * choice drawn at random, the later.
 */
final class ZonedDomain extends Domain<ZonedDateTime> {
  /** How far from a transition an edge is, the nearest first: a second, an hour, a day. */
  static final List<Duration> WIDTHS =
      List.of(
          Duration.ofSeconds(-1),
          Duration.ofSeconds(1),
          Duration.ofHours(-1),
          Duration.ofHours(1),
          Duration.ofDays(-1),
          Duration.ofDays(1));

  private static final Instant ANCHOR = DateDomain.ANCHOR.atStartOfDay().toInstant(ZoneOffset.UTC);

  private final DateTimeDomain times;
  private final Domain<? extends ZoneId> zones;
  private final LocalDateTime earliest;
  private final LocalDateTime latest;
  private final boolean onGrid;
  private final Map<ZoneId, List<Instant>> transitions = new ConcurrentHashMap<>();

  /**
   * {@code times} placed in {@code zones}, every edge within {@code earliest} and {@code latest};
   * none on a grid, {@code onGrid}, as a second either side of a transition is off it.
   */
  ZonedDomain(
      DateTimeDomain times,
      Domain<? extends ZoneId> zones,
      LocalDateTime earliest,
      LocalDateTime latest,
      boolean onGrid) {
    this.times = times;
    this.zones = zones;
    this.earliest = earliest;
    this.latest = latest;
    this.onGrid = onGrid;
  }

  @Override
  String shape() {
    return "inZones(" + times.shape() + "," + zones.shape() + ")";
  }

  @Override
  ZonedDateTime drawFrom(Source source) {
    var local = times.drawFrom(source);
    ZoneId zone = source.draw(zones);
    if (!ZoneDomain.region(zone)) {
      return ZonedDateTime.ofLocal(local, zone, null);
    }
    source.drewRegionZone();
    var edges = onGrid ? List.<Instant>of() : transitions.computeIfAbsent(zone, this::within);
    if (!edges.isEmpty() && source.edge(DateDomain.EDGE_SHARE)) {
      var at = edges.get((int) source.even(edges.size() - 1L));
      var width = WIDTHS.get((int) source.even(WIDTHS.size() - 1L));
      return at.plus(width).atZone(zone);
    }
    var placed = ZonedDateTime.ofLocal(local, zone, null);
    boolean repeated = zone.getRules().getValidOffsets(local).size() == 2;
    return repeated && source.flag(0.5) ? placed.withLaterOffsetAtOverlap() : placed;
  }

  /**
   * {@code zone}'s transitions whose every edge falls in the range, nearest the anchor first, the
   * earlier of two as near.
   */
  private List<Instant> within(ZoneId zone) {
    var rules = zone.getRules();
    var found = new ArrayList<Instant>();
    var from = earliest.minusDays(2).toInstant(ZoneOffset.MAX);
    var to = latest.plusDays(2).toInstant(ZoneOffset.MIN);
    for (var next = rules.nextTransition(from);
        next != null && next.getInstant().isBefore(to);
        next = rules.nextTransition(next.getInstant())) {
      var at = next.getInstant();
      if (WIDTHS.stream().map(width -> wall(at.plus(width), zone)).allMatch(this::inRange)) {
        found.add(at);
      }
    }
    found.sort(
        Comparator.comparing((Instant at) -> Duration.between(ANCHOR, at).abs())
            .thenComparing(Comparator.naturalOrder()));
    return List.copyOf(found);
  }

  private static LocalDateTime wall(Instant at, ZoneId zone) {
    return LocalDateTime.ofInstant(at, zone);
  }

  private boolean inRange(LocalDateTime wall) {
    return !wall.isBefore(earliest) && !wall.isAfter(latest);
  }
}
