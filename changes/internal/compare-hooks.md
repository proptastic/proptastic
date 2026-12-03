- **A search tries the values the code compared with.** In coverage mode the agent rewrites
  comparisons of two ints, of longs and `String.equals` to keep both sides while a search runs, and
  the search tries the most compared in its inputs: a header that must read FUZZ is found in about
  2,000 tries, where coverage alone stalled at FU after two million, and a name in about 20
  (decision 71).
