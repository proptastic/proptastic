- **Seeds draw other runs on threads.** As each step on threads now has its part drawn before it,
  the first steps or a thread, a seed printed by an earlier `rerun:` line of `.threads(n)` draws a
  different run. Pins replay as before.
