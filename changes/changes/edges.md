- **`.edges(…)` gives a domain edge values of your own.** `integers().atLeast(1).atMost(3000)
  .edges(1600, 1900, 2000)` draws one of them one try in 8, on top of the domain's own, so a bug at a
  value too rare to be drawn, such as a leap-year rule that forgets every 400th year, is found.
