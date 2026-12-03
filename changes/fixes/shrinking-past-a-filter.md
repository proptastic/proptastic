- **A failure under a filter shrinks past the values the filter rejects.** A binary search read
  each rejected value as a pass, so `integers().filter(n -> n % 2 == 0)` failing over 100 shrank to
  `150`, though `102` fails too. Once the other ways of shrinking are stuck, the few values just
  below each choice are tried, and it reaches `102` from every seed. A filter that keeps one value
  in ten or fewer can still stop a little short; `.map(…)` shrinks exactly.
