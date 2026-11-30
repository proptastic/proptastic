- **`any(…).with(Record::component, domain)` gives a component its own domain.**
  `any(Trade.class).with(Trade::quantity, integers().atLeast(1))` draws every other component by
  its type and the quantity from the domain given, wherever a `Trade` is drawn, however deep. The
  component is named by its accessor, so it compiles and refactors; one the type never holds is
  refused.
