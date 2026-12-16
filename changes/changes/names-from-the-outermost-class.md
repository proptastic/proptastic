- **A property in a nested class is named from its outermost class.** An event's `property`, a
  report's `name` and `explain` named `NestedTest$Inner$Deeper#keepsSizeDeep` as
  `Deeper#keepsSizeDeep`, so two classes `WhenDup` nested in different classes shared one; they
  now name it `NestedTest$Inner$Deeper#keepsSizeDeep`. `--only` and `explain` take that form, and
  still take `Deeper#keepsSizeDeep` when it names one property. Only that text changes: the id,
  which was the class's full name already, what a seed draws, saved counterexamples and the
  corpus are as they were (decision 180).
