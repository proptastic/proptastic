- **fuzz's `for` and `PROPTASTIC_HEARTBEAT` take ISO-8601's durations, as the budget does.** The
  Gradle and Maven plugins read `for=PT30M` and `PROPTASTIC_HEARTBEAT=PT30S` as `30m` and `30s`,
  as `PROPTASTIC_BUDGET` reads them, so one duration works for every edition and every setting
  that takes one. `for` still refuses no time, and refuses a time below zero.
