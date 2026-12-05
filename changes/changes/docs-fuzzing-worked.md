- **Coverage-guided fuzzing follows one header reader through twenty searches.** The concept page
  now starts from why random tries miss code behind a narrow check, and follows a reader whose bug
  only `CA FE BA BE 00` reaches through ten random searches of a million tries and ten guided
  ones, drawn as they climbed, with the inputs a search kept, how it changes them, the values the
  code compared with, what a search claims, when a better domain beats it, and where it can't go.
  Every count on it is from searches the build runs again; `proptastic fuzz`'s own outputs are
  from the same reader.
