- **A test's event and its corpus are named as its counterexample is.** An event's file, a
  corpus's folder and the folder of a search's kept inputs were the test's name with anything
  unusual made `_`, so `a b` and `a_b` shared one, as did `Foo` and `foo` on a Mac or Windows: a
  test could read another's event or run another's corpus. Each is now named by the counterexample
  file's rule, safe everywhere and no other test's:
  `events/bank.BankAccountTest_aTransferWithAFeeKeepsTheTotal__-64373114.json`.
