- **`numerals()` draws text that looks like a number, for code that parses one.** Mostly a whole
  number in decimal, a fraction one try in 4, shrinking toward `0`; one try in 8 text where parsers
  disagree: a sign or a point alone, `-0`, `00`, `1e5`, `0x1F`, `0X80000000`, `1L`, `NaN`,
  `Infinity`, ` 1 `, `1_000` and other scripts' digits. Provisional, as the list may grow
  (decision 154).
