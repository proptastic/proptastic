- **Name a draw with `.named("…")`.** `forAll(integers().named("amount in cents"), strings())`
  shows `amount in cents = 100` in the counterexample, `fails for any` and the sizes table, and
  `/* amount in cents */ 100` in the pin line. The label is for output only, so it needn't be a
  Java name; it wins over the parameter name javac kept, and names a draw where javac kept none.
