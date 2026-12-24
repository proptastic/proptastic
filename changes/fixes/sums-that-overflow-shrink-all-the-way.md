- **Large numbers that overflow when added shrink to the smallest pair.** A list of longs whose sum
  goes past `Long.MAX_VALUE` could stop at two huge numbers, as shrinking ran out of tries on small
  gains. It now ends at `[1, Long.MAX_VALUE]`, whichever seed found it. Such a failure's
  counterexample changes, and so does its id (decision 212).
