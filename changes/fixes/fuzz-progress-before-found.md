- **`proptastic fuzz` shows what a quick find reached.** A search that found a counterexample in
  its first second said `FOUND` with no `PROGRESS` before it, so the CLI showed 0 branches. The
  worker now sends one more `PROGRESS` just before `FOUND` (decision 70).
