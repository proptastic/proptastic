- **Docs on domains and the common patterns.** "Domains" says which values a property draws,
  from bounded numbers to records built with `domain(…, Trade::new)` and a choice of kinds with
  `oneOf`. "How values are drawn" says how often each domain draws what, how to change it, what
  can't be changed yet, and what a seed and shrinking do with it. A page for each pattern (round
  trip, idempotence, invariant, commutativity, conservation, compare with a reference and
  metamorphic) gives the problem it solves, a short example, the failure proptastic prints, and
  when to reach for it. The build runs every example, checks each failure shown, and measures
  each share the drawing page states. The overview pictures the inputs as a grid, and what example
  tests, properties and proofs each check of it; a references page lists the papers behind the
  patterns and shrinking.
