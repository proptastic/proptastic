- **Strings lean to more of the text that breaks code.** Beside the 50 edge characters, `strings()`
  draws letters whose case mapping changes their length or script (`ß`, `İ`, `ı`, `Σ`, `ς`, the
  Kelvin sign, `ſ`, `ﬁ`, `ǅ`), regex and template syntax (`$ { } ( ) [ ] . * + ? ^` and the
  backtick), digits other than ASCII's (`٠` to `٩`, `०`, `０`, `１`, `²`), the formula triggers `=`,
  `-`, `@` and `＝`, whole grapheme clusters (a family, a flag, a skin tone, a keycap) and look-alikes
  (`ᴮ`, `Ａ`, `ℌ`, Cyrillic `а`, Greek `Α`). A string's first edge is a formula trigger one time in
  8, and one time in 16 the whole string is one whose `hashCode` breaks code:
  `"polygenelubricants"`, `"f5a5a608"`, `"Aa"` or `"BB"` (decisions 143, 144, 147, 152, 155, 156
  and 159). Each is still plain characters in strings' order, so it shrinks toward `a` and a saved
  counterexample replays as before; a seed draws other strings than it did.
