- **Decimals and UUIDs: `decimals().places(2)` and `uuids()`.** A `BigDecimal` is drawn as a scale,
  up to `.places(n)`, 10 unless said, then an unscaled value in one 64-bit choice, so a
  counterexample shrinks toward fewer places, then toward zero; bounds that need a wider unscaled
  value are refused, naming the limit. About one try in five is an edge: zero at the most places, a
  tie ending in 5, and one value at two scales, `1.0` and `1.00`. A UUID is version 4 or 7, valid
  by construction, with the nil and max UUIDs as edges, shrinking toward
  `00000000-0000-4000-8000-000000000000`. `any(…)` draws both (decision 82).
