- **The contract pins the choices' text and golden counterexample ids.** `counterexamples` in
  `contract/v1.json` gives the choices' grammar with examples to read and to refuse, the
  counterexample file's lines, and ids for six property and choices pairs, which `ContractTest`
  checks against the store's own hash and reader. Every edition's contract test checks them, its
  `goldenIds` binding (E23); decision 66 says an id is made once and kept.
