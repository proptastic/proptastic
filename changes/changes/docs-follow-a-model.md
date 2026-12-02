- **"Follow a model" reworked.** The page opens with the desk's problem, defines a model, TLA+, TLC,
  Lean and Lake before it uses them, and shows every pass and failure as the build prints it. The
  model is one class, `DeskModel`, with `process()` to start it. A new section says why a spec
  needs a `last` history variable, and what it costs.
