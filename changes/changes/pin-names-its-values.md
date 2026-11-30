- **A pin line names its values.** With several draws, `.example(50L, 0L, 50L)` left a reader to
  count positions against the counterexample line. Each value now follows a comment naming its
  draw, `.example(/* aliceHas */ 50L, /* bobHas */ 0L, /* amount */ 50L)`, which still compiles
  where it's pasted, in Java and in Kotlin. One draw, or a check whose parameter names javac didn't
  keep, pins as before.
