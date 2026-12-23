- **Search or run some of your properties without listing them.** `only='*RoundTrip*'` chooses every
  property with an id or a name the pattern matches, where `*` is any run of characters, and
  `skip='*Slow*'` leaves properties out, whatever `only` and `at` choose: `-Pproptastic.only` and
  `-Pproptastic.skip` on Gradle, `-Dproptastic.only` and `-Dproptastic.skip` on Maven, for `run`,
  `fuzz` and `corpus`. A property called exactly what you typed still wins, and a pattern that
  matches nothing, or a `skip` that leaves nothing, is an error. Quote a pattern, as a shell reads
  `*` itself.
