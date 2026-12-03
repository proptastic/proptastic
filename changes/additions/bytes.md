- **Byte strings, and base64 and hex: `bytes().inBase64()`.** `bytes()` draws a `byte[]`, sized as
  a list is, each byte 0x00 the simplest, with empty, all-zero and all-0xFF arrays as edges;
  `any(byte[].class)` draws from it. `.inBase64()`, or `.inBase64(encoder)` for the base64 your
  code speaks, and `.inHex()` draw the bytes as text, always their canonical encoding, so a shrink
  stays valid; `.nonCanonical()` draws what a strict decoder must refuse, such as non-zero pad bits,
  which Java's own decoder takes (decision 88).
