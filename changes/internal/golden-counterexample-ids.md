- **The contract pins the choices' text and golden counterexample ids.** `counterexamples` in
  `contract/v1.json` gives the choices' grammar with examples to read and to refuse, the
  counterexample file's lines, ids for six property and choices pairs and corpus entry names for
  five choices, which `ContractTest` checks against the store's and the corpus's own hashes. Every
  edition's contract test checks them, its `goldenIds` binding (E23); decision 66 says an id is
  made once and kept, and a corpus entry's name the same.
