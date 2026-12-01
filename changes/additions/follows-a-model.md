- **A property can follow a model.** `.follows(model, answer)`, in place of `.check`, asks a model
  for every try's answer and fails where the code's differs, shrinking to the smallest input where
  they part. A model is any program that speaks one line of JSON per line: `lean(project,
  executable)` for a Lean model built with `lake build`, which can name the theorems it proved, or
  `command(…)` for any language. A pass fails too when one of the model's outcomes never came up,
  unless `.unreachable(outcome, reason)` says why it can't. The guide is "Follow a model".
