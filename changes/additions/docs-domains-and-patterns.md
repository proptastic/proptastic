- **Docs on domains and the common patterns.** "Domains" says which values a property draws,
  from bounded numbers to records built with `domain(…, Trade::new)` and a choice of kinds with
  `oneOf`. A page for each pattern (round trip, idempotence, invariant, commutativity,
  conservation, compare with a reference and metamorphic) gives the problem it solves, a short
  example, the failure proptastic prints, and when to reach for it. The build runs every example
  and checks each failure shown.
