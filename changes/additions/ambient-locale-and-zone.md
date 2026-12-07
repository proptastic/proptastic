- **`.ambient()` runs each try under a drawn default locale and time zone.** Java formats, parses
  and upper-cases with the JVM's defaults, so code that passes on one machine can fail on another
  set to Turkish or to Sydney time. `forAll(…).ambient()` draws, after the property's own values,
  a locale (`Locale.ROOT`, tr-TR, de-DE, ar or th-TH-u-nu-thai) and a zone from those `zones()`
  draws, sets both for the check and puts the JVM's own back after it. A failure shrinks toward
  `Locale.ROOT` and UTC and names the locale and zone it needs. Off unless asked; run such tests
  apart, as the defaults are the whole JVM's.
