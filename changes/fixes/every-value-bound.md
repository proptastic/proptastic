- **A domain that goes on growing no longer runs a pass out of memory.** After a random pass,
  proptastic counts the domain's values to say whether `.exhaustively()` could check them all; for
  a set, whose repeated elements leave it the same size, or an unbounded list, each value counted
  took two more choices than the last, so a pass of 8,000 tries of `sets(integers())` ran out of
  memory. Counting now stops at a draw of more than 1,000 choices, as no such domain is small, and
  `.exhaustively()` refuses one at once.
