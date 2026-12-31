- **Date-times and instants shrink past midnight.** A check that fails from part way through a day,
  such as `instants()` saved as 32-bit seconds, which breaks at 2038-01-19T03:14:08Z, stopped
  shrinking at the next midnight, 2038-01-20T00:00:00Z. It now goes on to the earliest time that
  fails, in `dateTimes()`, `instants()`, `.inZones(…)` and `.inSerials(…)`. What a seed draws is
  unchanged, and saved counterexamples and replay tokens bring back the same input.
