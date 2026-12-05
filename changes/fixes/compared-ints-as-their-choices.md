- **A fuzz search puts a compared int into `integers()` as that int.** An int's choices go 0, 1,
  -1, 2 and on, but a search put a value the code compared with straight in as the choice, so
  `x == 1000` drew -500 and `x == -1000` drew -2,147,483,148, and neither was tried. A compared
  number now goes into an `integers()` or `longs()` choice as the choice that draws it, 1000 as 1999
  and -1000 as 2000, bounded and `.excluding(…)` ranges among them. Five guided searches of 2,000
  tries each now find both (decision 71).
