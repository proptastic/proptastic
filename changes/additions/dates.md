- **Dates: `dates().atLeast(a).atMost(b).excluding(SATURDAY, SUNDAY).excluding(holidays)`.** A
  `LocalDate` in 1900 to 2100 unless bounded. `.excluding` takes days of the week, a set of dates or
  a predicate, and `.on(…)` keeps only the days of the week given; the days they allow are listed
  once and drawn by index, so nothing is filtered away and no shrink lands on a day left out. About
  one try in five is a calendar edge: a leap day, a month end, the ISO week-year's seam, a quarter
  end, and the days a business calendar turns on. A counterexample shrinks toward Monday 1 January
  2001, or the allowed day nearest it, and a failure only leap days cause shrinks to 29 February
  2000. A pin line spells a date `LocalDate.of(2000, 2, 29)` (decisions 79 and 80).
