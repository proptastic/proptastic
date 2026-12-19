package io.proptastic;

import java.time.ZoneId;
import java.time.zone.ZoneRulesProvider;
import java.util.List;
import java.util.stream.Stream;

/// Region zones, `ZoneId`s, from the list the contract pins (`calendar.zones`), UTC first, so a
/// counterexample shrinks toward it (decision 91). Their rules are the JDK's copy of the tz
/// database, which a JDK update or TZUpdater changes, so a failure that drew one names that copy's
/// version, [#tzdb()].
final class ZoneDomain extends Domain<ZoneId> {
  /// The zones, as `calendar.zones` lists them: UTC; zones whose summer and winter offsets differ
  /// by an hour, half an hour, or where standard time is the summer's (Dublin); zones that aren't a
  /// whole hour from UTC; and zones whose rules changed lately (Mexico City, Apia).
  static final List<ZoneId> ZONES =
      Stream.of(
              "UTC",
              "Europe/London",
              "America/New_York",
              "Europe/Dublin",
              "Australia/Lord_Howe",
              "America/St_Johns",
              "Pacific/Chatham",
              "Asia/Kolkata",
              "Asia/Kathmandu",
              "America/Mexico_City",
              "Pacific/Apia",
              "Africa/Casablanca",
              "America/Sao_Paulo")
          .map(ZoneId::of)
          .toList();

  ZoneDomain() {}

  /// The version of the tz database the JDK's zone rules come from, `2026e`.
  static String tzdb() {
    return ZoneRulesProvider.getVersions("UTC").lastKey();
  }

  /// Whether `zone`'s offset can change: a region zone's, not UTC's or an offset's.
  static boolean region(ZoneId zone) {
    return !zone.getRules().isFixedOffset();
  }

  @Override
  String shape() {
    return "zones";
  }

  @Override
  ZoneId drawFrom(Source source) {
    var zone = ZONES.get((int) source.choice(ZONES.size() - 1L));
    if (region(zone)) {
      source.drewRegionZone();
    }
    return zone;
  }
}
