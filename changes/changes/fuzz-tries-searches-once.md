- **fuzz with `--tries` and no `--for` searches each property once.** It searched round and round
  until stopped; now each property's search ends after exactly that many tries, with no time
  limit, and fuzz ends. The worker stops at the count itself, where it was told to stop up to a
  second late, so the count is exact.
