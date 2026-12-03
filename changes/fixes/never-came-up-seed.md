- **A model's outcome or a spec's action that never came up names its seed.** The failure said
  how many tries it counted, but not the seed they were drawn from, so a run with no seed set that
  failed this way couldn't be run again. It now says `(seed 0x…)` after the count, and ends with
  the `rerun` line, as every other failure does (decision 77).
