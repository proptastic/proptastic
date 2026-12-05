- **Values a step makes, for later steps to use.** A stateful test's step can keep what it made,
  such as the number of an account it opened, and a later step can draw one of the values kept so
  far: `var accounts = handles("account")`, `.step("open", bank -> accounts.keep(bank.open()))`,
  then `accounts` in a domain's place, `.step("deposit", accounts, amounts(), Bank::deposit)`.
  `accounts.drop(account)` says a step is done with one. A failure names each by the order it was
  kept, `var account1 = open()` then `deposit(account1, 1)`, and pins it as
  `step("deposit", handle("account", 1), 1L)`. Shrinking that deletes the step that made a value
  makes the steps that used it use another, or skips them. Steps that draw no handles draw as
  before, so their seeds reproduce the same runs.
