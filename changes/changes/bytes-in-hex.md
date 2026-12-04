- **A byte string shows in hex: `HexFormat.of().parseHex("cafebabe0000")`.** The counterexample
  line and the pin line showed a `byte[]` signed and in decimal, `[-54, -2]` and
  `new byte[] {-54, -2}`; both now show its bytes in hex, in a form that compiles where it's
  pasted (decision 93).
