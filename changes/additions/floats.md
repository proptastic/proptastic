- **Floats: `floats()`.** A `float` drawn by `doubles()`'s laws in its own range, so
  `Float.MAX_VALUE` is an end rather than an infinity a rounded `double` lands on; `any(float.class)`
  draws from it. Unbounded, both float domains now also draw `-0.0` and the smallest subnormal,
  among `NaN` and the infinities one try in 16 (decision 88).
