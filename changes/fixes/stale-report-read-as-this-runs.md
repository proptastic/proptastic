- **The Maven plugin reads only the test reports this run's build wrote.** It compared each
  report's time against the build's start rounded down to the second, so a report the last run
  wrote in that same second was read as this run's, and the build could fail when no property did.
  It now snapshots the reports before the build and reads only those new or changed after it, so a
  stale report is never this run's, whatever the file system's time is to.