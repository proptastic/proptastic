- **Steps from an interface, typed.** Mark an interface of steps `@StepBuilder` and proptastic's
  annotation processor writes `BankingSteps`, with a typed method for each step
  (`BankingSteps.steps(Accounts::new).deposit(people(), amounts())`), and `BankingStep`, which pins
  one (`.example(BankingStep.deposit("alice", 1L))`), as a failure's `pin it:` line now writes it.
  A renamed step, or one whose arguments change, then fails to compile rather than at run time.
  Hand-written steps are unchanged; "Stateful testing" shows both, and when to pick which.
