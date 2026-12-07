- **`proptasticFuzz` and `proptastic:fuzz` take a seed, and say theirs.** Every search's seed is
  drawn from `-Pproptastic.seed=0x…` (`-Dproptastic.seed` in Maven), or from one fuzz draws and
  prints on its first line and in its summary, `searched 4.2s · 18,409 tries · seed 0x5eed ·
  nothing found`. A find's `Next:` says how to search again, and the report's `fuzz` gains `seed`.
  With the same build, fuzz area, workers and `--tries`, the same seed repeats a search.
