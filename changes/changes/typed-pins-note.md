- **A pin by name says where typed pins come from.** A stateful failure whose steps are written by
  hand pins them by name, `step("withdraw", 60L)`, which compiles whatever name it says. Its pin now
  ends with a dim note, `// typed pins come from @StepBuilder`, under it when stacked, so a reader
  learns that generated steps pin as calls the compiler checks. Steps a step builder generated, and
  record steps, pin as before, with no note.
