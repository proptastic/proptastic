- **Shrinking reaches the least failing value where it used to stop short.** A failure that comes
  and goes along the number line (a round trip that drops a leading zero fails on 1 to 9 cents in
  every hundred) shrank to whatever a binary search last landed on, `cents = 167301` or `101` from
  some seeds, though `1` fails too: a value is now halved again while its half still fails. And a
  map's entry, its flag, key and value three choices, can be deleted from the middle, so a map
  shrinks to the entries that fail, not keep ones that play no part.
