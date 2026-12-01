- **A counterexample names its records' components.** `order = new Order(0, 1, 1)` left the reader
  to count which number was which. A counterexample holding a record now ends with a comment naming
  each record type's components, `order = new Order(0, 1, 1)  // Order(held, quantity, limit)`, so
  the line still pastes as Java. Stacked, the comment is a line of its own under the value. A value
  holding no record has none.
