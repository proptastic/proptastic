- **Docs that start from the bug.** A docs site, in `docs/`: its landing page opens with a bug a
  hand-written test misses, then says what a property is. "A bank account" builds one property up
  in four steps, from a single transfer to an invariant checked after every operation, and shows
  the failure proptastic prints, `pin it:` line included. The build compiles and runs every
  example, and fails if a page's code or failure output drifts from what the code prints.
