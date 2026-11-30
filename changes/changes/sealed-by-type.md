- **`any(…)` draws sealed interfaces and classes.** A sealed type is a `oneOf(…)` of the subtypes it
  permits, in order, the first the simplest, so `any(Order.class)` draws market and limit orders. A
  type that holds itself, such as `record Add(Expr left, Expr right) implements Expr` or a tree with
  a `List` of children, is drawn too, and every draw ends; a record that holds itself with no way to
  stop is refused with what to change.
