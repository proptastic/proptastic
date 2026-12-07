- **mutastic runs on proptastic's own code.** A baseline of the mutants the library's tests miss
  today is in `.mutastic/baseline.yaml`. A pull request fails on a new miss on the lines it
  changed; every night two of 32 shares run, covering every mutant in 16 nights, and every week the
  whole run, on a machine of the project's own, is held to its floor and prunes the baseline
  (`.github/workflows/mutants.yml`, `scripts/mutants-week.sh`).
