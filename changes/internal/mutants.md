- **mutastic runs on proptastic's own code.** A baseline of the mutants the library's tests miss
  today is in `.mutastic/baseline.yaml`. A pull request fails on a new miss on the lines it
  changed; every night every mutant runs, split across 16 jobs, with no new miss and the score at
  or above its floor (`.github/workflows/mutants.yml`).
