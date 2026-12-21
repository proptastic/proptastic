- **A double prints the same on Java 17 as on Java 25.** A failure wrote a `double` or `float` with
  the JDK's own `toString`, which before JDK 19 sometimes kept a digit too many: on 17, 1e23 was
  `9.999999999999999E22` and the double nearest 1e-322 `1.0E-322`, where 25 writes `1.0E23` and
  `9.9E-323`. Every JDK now prints JDK 19's shortest form (decision 195), on the counterexample and
  in the pin, so a printed double can change on a JDK before 19. What a seed draws doesn't change,
  nor do counterexample ids, which come from the choices.
