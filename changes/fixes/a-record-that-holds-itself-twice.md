- **`any(…)` ends a record that may hold itself more than once.** `any(Tree.class)`, for a
  `record Tree(int value, Optional<Tree> left, Optional<Tree> right)`, drew each child three times
  in four, so two thirds of its trees grew until the stack overflowed. Four levels down, such an
  optional is now empty. A seed draws something else where a draw went that deep, in a record with
  one `Optional` of itself too.
