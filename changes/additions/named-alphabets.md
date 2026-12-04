- **Named alphabets, and strings that aren't blank or span lines.** `strings().from(…)` takes
  several alphabets, and eight common ones have names: `DIGITS`, `HEX_DIGITS`, `LOWERCASE`,
  `UPPERCASE`, `LETTERS`, `ALPHANUMERIC`, `PRINTABLE_ASCII` and `WHITESPACE`, as in
  `strings().from(LETTERS, DIGITS)`. `.nonBlank()` draws text with a character that isn't
  whitespace and `.singleLine()` text with no line break, both built so rather than filtered, so
  no try is discarded (decision 96).
