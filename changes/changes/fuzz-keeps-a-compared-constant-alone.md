- **Fuzz keeps a compared constant alone.** A guided search noted both sides of each comparison
  its input reached, so the input's own side, different every time, crowded out the constant the
  code waits for. A comparison with a constant now notes the constant alone, and an input notes its
  first 64 comparisons rather than its last. On the fuzzing page's signed reader the search finds
  the bug in 518 to 1,709 tries, from 2,346 to 8,080.
