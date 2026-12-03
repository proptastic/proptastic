- **The contract selects several Maven properties as Surefire reads them.** Java's `hosts` binding
  said several properties were joined by `+` in one `-Dtest`. Surefire joins only one class's
  methods with `+`, and classes with commas: `-Dtest='A#one+B#two'` runs `A#one` alone, and says
  nothing of `B#two`. The binding now says so, with Failsafe's `-Dit.test` in the same form, and
  `-Dtest='!*'` when only Failsafe's properties are chosen.
