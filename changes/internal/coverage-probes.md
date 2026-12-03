- **The agent adds coverage probes, for coverage-guided fuzz.** `;coverage` after its packages,
  `=com/example/;points,coverage`, puts a probe at each method's entry and each branch target of the
  rewritten code, counted into `io.proptastic.Probes` by edge, each probe's id stable across runs,
  and says how many it added. Nothing reads them yet: the fuzz worker will (decision 66).
