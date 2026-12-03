- **An agent finds races in plain code: `-javaagent:proptastic-agent.jar=com/example/`.**
  `.threads(n)` switched threads only between steps and at `lock(…)`s. The optional
  `proptastic-agent` jar rewrites the packages you name as they load, so a run switches before
  their field reads and writes, at their monitors and locks, around `wait` and `notify`, and before
  their concurrent calls: a lost update, a class guarded only by `synchronized`, a forgotten lock, a
  deadlock through monitors and a `wait` without its loop are found, `paused before it writes
  Counter.count`, `monitor of Transfers.london`. It needs JDK 24 or later in the test JVM
  (decision 65).
