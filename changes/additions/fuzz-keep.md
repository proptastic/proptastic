- **A cap on the inputs a search keeps.** `.proptastic/fuzz/` grew with every search. A property
  now keeps at most 1,000 inputs there, or as many as `PROPTASTIC_FUZZ_KEEP` says, and past that
  a search drops the least useful first: those that reached nothing new, then those that first
  reached the fewest features (decision 99).
