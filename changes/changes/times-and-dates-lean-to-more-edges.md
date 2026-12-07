- **Times, dates and zones lean to more edges.** `times()` draws, one try in five, the times of day
  where 12- and 24-hour clocks and rounding break: 00:00, 12:00, 13:00 and the seconds before them,
  23:59:59, the day's last nanosecond, and the half millisecond and half microsecond either end of
  the day that round across midnight; a bound or `.every(…)` keeps only those it holds.
  `dateTimes()` and `instants()` draw their times as before. `dates()` adds the GPS and NTP
  rollovers, 1999-08-21 and 22, 2019-04-06 and 07, 2036-02-07, and 2038-11-20 and 21, to the class
  where 32-bit seconds turn, and `zones()` adds America/Sao_Paulo, where some days had no midnight.
  A saved `times()` choice from before replays as a different time, as the edge flag is a new
  first choice. The round-trip pattern gains a section on dates and times.
