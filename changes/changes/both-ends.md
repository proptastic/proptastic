- **A whole number's range is drawn at both ends.** Only the end farther from 0 was leaned to, so
  `integers()` drew `Integer.MIN_VALUE` one try in 16 but almost never `Integer.MAX_VALUE`, and
  `integers().atLeast(-100).atMost(100)` drew 100 less than once in 100. The near end is now drawn
  as often as the far end, one try in 16. Seeded runs draw other values than they did.
