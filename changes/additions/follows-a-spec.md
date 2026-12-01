- **A stateful test can follow a TLA+ spec.** `.follows(spec(name, graph, variables, within))`
  checks after every step that the step the code took is one the spec allows from the state before
  it, reading the state graph TLC dumped. The spec keeps a `last` history variable, so a step the
  code silently drops is caught; a state outside the constants TLC checked is counted as having
  left the model, and every action of the spec must come up. The guide "Follow a model" shows it.
