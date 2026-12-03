- **`strings().from(…)` draws strings from an alphabet.** `strings().from("ACGT")` draws only those
  characters, each as often as another, the first the simplest, so a counterexample shrinks to
  `"A"`. It bounds as any string does: `.ofLength(atLeast(1), atMost(12))`, before or after.
