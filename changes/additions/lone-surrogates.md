- **`strings().loneSurrogates()`.** Draws strings that may hold half a surrogate pair alone, as a
  cut, a `char` loop or a lenient decoder leaves one: the 2,048 surrogates come last in strings'
  order, and U+D800, U+DBFF, U+DC00 and U+DFFF are edges. A lone surrogate counts one toward the
  length, shrinks toward `a` and prints escaped, `"\ud800"`. Without it a string never holds one
  (decision 163).
