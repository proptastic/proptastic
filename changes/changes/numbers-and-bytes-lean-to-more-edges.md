- **Numbers and bytes lean to more of the values that break code.** Whole numbers draw each width's
  most, least and one past, and 2^53 and one either side, one try in 16, where they're in range and
  not an end: `integers()` 127, 128, 32,768 and the rest, `longs()` and `bigIntegers()` up to 2^53
  + 1. `doubles()` and `floats()` draw, bounded or not, the amounts money code breaks on (`0.1`,
  `0.29`, `4.35` and others, each either way), rounding ties, the largest double below a half, 2^53
  and the next double, `MIN_NORMAL`, `1.0E7` and `0.001`. `decimals()` draws ties further along,
  just below a tie (`1.2499`), negative ties and, in Java, a negative scale (`1E+2`). `bytes()` draws
  invalid UTF-8: an overlong `/`, an encoded surrogate, a cut sequence, a stray continuation byte,
  the byte-order mark and a code point past U+10FFFF (decisions 145, 148, 149, 157 and 158). Saved
  choices decode as before but for bounded doubles, floats, decimals and bytes, whose edges add a
  choice or a kind; a seed draws other values than it did.
