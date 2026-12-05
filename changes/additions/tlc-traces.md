- **A spec too big for a graph is followed by TLC traces.** A graph is worth committing up to about
  10,000 states, so past that the build plugins (and the build's `tlc` tasks) stop TLC, write no
  `.dot`, and say why. With no graph beside the spec, `spec(…)` follows it by TLC traces: once the
  runs are done, each distinct step they took goes to TLC in one job for the property, at the
  constants the config sets, however large. A step TLC doesn't allow fails as the graph's does,
  `allowed`, `did` and `differs` from one more TLC run, and shrinks, each step TLC judged kept so a
  shrink sends only new ones. The pass names the way: `(TLC traces: 673 steps, 16 distinct)`.
  It needs `PROPTASTIC_TLC`; without it the pass says the steps weren't checked. The state must
  give every variable the spec declares, and a value past TLC's 32-bit integers leaves the model.
