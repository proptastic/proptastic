- **The contract compares states by each edition's equality.** Steps on threads check that some
  order, one at a time, leaves a state equal to the one the threads left. The contract now says
  equal by the edition's own equality, and prints a state's text only when the steps have one, and
  `threw` only where an edition can tell a failure from a failed assertion. Java's binding is
  unchanged: a `toString` the state's type defines, and any `Throwable` but an `AssertionError`.
