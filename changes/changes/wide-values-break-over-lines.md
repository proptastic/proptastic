- **A wide counterexample breaks over lines, and its pin line still compiles.** In the stacked
  form, a value too wide for its line breaks as google-java-format breaks a call: nested records,
  lists, maps and optionals an item a line, four spaces further in, and each draw on a line of its
  own. The pin line breaks the same way. A nested record or enum is now named from its top-level
  class, `new Orders.Line("", 0, Orders.Status.OPEN)` where it printed `new Line("", 0,
  Status.OPEN)`, which compiled only inside `Orders`; one nested in the test's own class keeps its
  short name.
