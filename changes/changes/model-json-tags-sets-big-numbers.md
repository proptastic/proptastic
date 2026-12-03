- **A model's JSON tags variants, compares sets as sets and keeps big numbers exact.** A sealed
  interface's record is sent as `{"Deposit": {"amount": 5}}`, or `"Close"` for one without
  components, as Lean's derived `ToJson` and Rust's serde write it, where before two variants with
  the same components sent the same JSON. An answer that's a set matches the model's array in any
  order. A `BigInteger` is a whole number at any size, sent with every digit and read back exactly,
  where before it became a double and a model's number past 64 bits failed to parse.
