- **Times, date-times, instants, durations and offsets.** `times()`, `dateTimes()`, `instants()`,
  `durations()` and `offsets()` draw `java.time`'s own types, bounded by the same words as numbers.
  A time is a whole second most tries and has a fraction one try in 8, shrinking toward midnight,
  the fraction first; a date-time is a date as `dates()` draws it, edges and all, then a time on
  it; an instant is one in UTC. Durations are signed, with edges at zero, a nanosecond, a second,
  23 hours, a day and 25 hours; offsets are whole minutes from -18:00 to +18:00, with UTC, the half
  and quarter hours and the extremes as edges. `.every(Duration.ofMinutes(15))` keeps times on a
  grid from midnight, and `.inZones(offsets())`, provisional, places a date-time in a zone. Pin
  lines spell each as source: `LocalTime.of(9, 30)`, `Duration.parse("PT25H")` (decision 81).
