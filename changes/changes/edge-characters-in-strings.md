- **Strings lean to the characters that break text handling.** About one character in four drawn
  at random is an edge character: `\`, `|`, quotes and other separators, whitespace beyond the
  space, the ends of ASCII and Latin-1, characters past the Basic Multilingual Plane, combining
  marks and joiners, and bidi controls. A string of up to 8 characters now holds a `|` or `\`
  4.9% of the time, not 1.1%, and a combining mark 9.0%, not 0.3%. A character is still one
  choice in the same order, so shrinking still lowers it toward plain ASCII, and saved
  counterexamples and corpus entries decode as before; but a seed now draws other strings than it
  did, so a rerun line printed before this release draws other inputs.
