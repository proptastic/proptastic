- **A spec needn't keep `last` to be followed.** A stateful test following a TLA+ spec needs each
  step to say which action it was and for what, and a spec had to keep a `last` history variable
  for that. `io.proptastic.tla.Followed` now writes a module that extends the spec and adds it, so
  the spec stays as its design wrote it: run TLC on that module, and `spec(…)` reads each edge's
  action from `last`. A spec that keeps `last` itself works as before.
