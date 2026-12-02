- **A pass on threads says what it searched.** `.threads(n).check()` prints a line when it passes:
  how many runs, the schedules it ran (`every schedule with up to 2 preemptions: 4,812`), and what
  it checked on each, then how sure it is of runs drawn as these were. A run that reached the cap
  of 1,000 schedules claims only the preemption bounds it searched in full.
