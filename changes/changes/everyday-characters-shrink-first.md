- **A string shrinks to everyday characters first.** A property on Java's `length()` shrank
  `length() > 5` to `"aa𐀀𐀀"`, four characters that Java counts as six, as it took fewer choices
  than `"aaaaaa"`. A counterexample with fewer characters past printable ASCII is now the simpler,
  so it shrinks to `"aaaaaa"`, and a list of strings to `["aaaa"]` (decision 43).
