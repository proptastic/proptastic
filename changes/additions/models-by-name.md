- **Models have a standard place, and are named without a path.** TLA+ specs go in `models/tla` and
  a Lake project in `models/lean`, at the top of the project. `spec("Reserve", …)` reads the graph
  TLC dumped, `models/tla/Reserve.dot`, and `lean("Trading")` runs `trading`, the program Lake built
  in `models/lean`. `proptastic.models` moves the directory, and a path still works. "Follow a
  model" shows where each file goes.
