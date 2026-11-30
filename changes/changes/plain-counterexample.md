- **The counterexample line shows numbers as they're written.** It printed them in Java's source
  form, `aliceHas = 50L, bobHas = 0L`, which is for pasting, not reading. Now it's `aliceHas = 50,
  bobHas = 0`, and `-2147483648` and `NaN` for `Integer.MIN_VALUE` and `Double.NaN`; the `pin it:`
  line keeps the source form, so it still compiles where it's pasted.
