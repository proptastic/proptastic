- **A counterexample's file name is safe everywhere and no other test's.** It was the test's name
  with anything unusual made `_`, so `a b` and `a_b` shared a file, as did `Foo` and `foo` on a Mac
  or Windows, and a test could replay another's counterexample; a name starting `CON.` was refused
  on Windows, and one starting with a dot was hidden. A name is now at most 80 safe characters of
  the test's name, never hidden or a Windows device, then `-` and a hash of the name exactly:
  `bank.BankAccountTest_aTransferWithAFeeKeepsTheTotal__-64373114.txt`.
