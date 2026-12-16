- **A property whose Lean model isn't built is skipped, not failed, off CI.** Where Lean isn't
  installed or `lake build` hasn't run, a property following `lean(…)` makes no tries and is
  skipped as its test framework skips a test, with one line naming the model, its program and
  `lake build`. Under `CI` it fails as before, so a pipeline can't go green with a model
  unchecked; `PROPTASTIC_MODEL_UNAVAILABLE_SKIP=on` or `off` chooses either way. A model that
  starts and then goes wrong, and a `command(…)` or `java(…)` model that can't start, still fail.
