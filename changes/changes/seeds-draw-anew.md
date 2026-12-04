- **A seed draws different values than in earlier builds.** A `rerun:` line an earlier build
  printed no longer draws the inputs it drew then. Saved counterexamples, corpus entries and pins
  still replay, as they replay by their choices, not by the seed. Seeds a few apart now draw
  unrelated values, where seeds 1, 2 and 3 drew nearly the same ones a few tries apart.
