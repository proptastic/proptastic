- **Every draw is typed, end to end.** A choice sequence keeps each choice's bound from the try
  that drew it through the shrinker, a saved counterexample and a corpus entry, and domains draw only
  through their `Source`, which a test holds them to. The shrinker no longer pairs or swaps
  choices drawn under different bounds, such as a list's flag and its element, which saves runs.
