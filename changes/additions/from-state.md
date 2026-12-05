- **A step's argument from the state.** `fromState(state -> domain)` in a domain's place draws a
  step's argument from a domain the state gives as the run reaches the step:
  `.step("withdraw", fromState(purse -> longs().atLeast(1).atMost(purse.balance())), …)` draws
  only amounts the purse holds, where `assume(amount <= purse.balance())` threw most tries away.
  The step's precondition is checked before its arguments are drawn, so the domain can rely on it.
