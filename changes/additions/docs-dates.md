- **A guide to dates.** "Dates" starts from the leap-day, day-366 and week-year bugs and shows how
  `dates()` finds them: the calendar's edges, business days by construction with `.excluding` and
  `.on`, the properties a business calendar keeps, settling at T+1, a clock that goes backwards,
  and spreadsheet serial dates with `.inSerials`. "Domains" gains a type from another library:
  Joda-Time's dates mapped from `dates()`, and Joda-Money's amounts drawn as minor units, the
  recipe for money with a currency.
