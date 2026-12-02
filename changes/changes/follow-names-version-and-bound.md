- **Following a model says which version, and how sure a pass is.** A failure leads with the
  verdict, `does not follow model Trading.reserve 0.1.0 (Lean)` or `does not follow spec Reserve
  sha256:a125e337 (TLA+)`, and a pass names the same version. The version is the model's own (a
  Lake package's `version`, a spec's `\* version:` comment, or `"version"` in the protocol's first
  line), else a hash of its sources. A pass adds `how sure: 0 of 100 tries failed, so under 3% of
  inputs drawn this way fail it (95% confidence)`: the rule-of-three bound over the random tries,
  about what was drawn, not the inputs code meets in use.
