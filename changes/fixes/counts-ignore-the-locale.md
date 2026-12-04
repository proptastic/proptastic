- **Counts read the same on every machine.** Some counts and shares were written in the JVM's
  default locale, so a German machine printed `failed after 1.501 tries` and `42,0%`, and a Swiss
  one `1’501`. Every number proptastic writes now uses English commas and a point, whatever the
  locale (decision 72).
