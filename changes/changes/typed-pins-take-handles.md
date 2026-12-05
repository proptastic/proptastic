- **Typed pins read as the steps do, handles included.** A failure of generated steps pins them as
  the calls they are, `.example(open(), deposit(account(1), 1L), transfer(account(1), account(1),
  1L))`, line for line as `shrunk steps:` reads them (`var account1 = open()`, `deposit(account1,
  1)`), with a dim note naming the import the pin needs, `// import static bank.BranchingStep.*`.
  Mark a step builder's handles with `@Handle("account")`: on a method, its step keeps what the
  method returns; on a parameter, the step draws one the run kept, so its generated method takes no
  domain for it. The generated `BranchingStep.account(1)` names a handle in a pin, typed or by name,
  `step("close", account(1))`. Breaking: a generated pin was `BankingStep.deposit("alice", 1L)`,
  and a generated step that drew a handle pinned by name; the old qualified call still compiles and
  replays. "Stateful testing" shows handles from an interface.
