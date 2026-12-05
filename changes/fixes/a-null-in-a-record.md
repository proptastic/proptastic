- **A null in a counterexample prints as `null`.** A failing input whose record held a null, such as
  `new Note("ann", null)`, threw a `NullPointerException` while the failure was written, and the
  counterexample was lost with it. It now prints, and its pin line is
  `.example(new Note("ann", null))`. A list, set or map holding a null still prints, with the seed
  to pin it, since `List.of` and `Map.of` can't hold one.
