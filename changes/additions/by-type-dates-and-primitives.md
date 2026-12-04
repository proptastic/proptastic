- **`any(…)` draws every primitive, dates and times, and primitive arrays.** A record with a
  `byte`, `short`, `char`, `float`, `BigInteger`, `byte[]` or a `java.time` component was refused
  as `no domain for …`; each is now drawn from its own word, so
  `.with(Trade::tradeDate, dates().excluding(SATURDAY, SUNDAY))` reaches a date component. Pin lines
  spell each as source, `(byte) -1`, `'a'`, `1.5f`, `new byte[] {1, -1}`, and a model's JSON
  writes a date or a time as its ISO 8601 text (decision 84).
