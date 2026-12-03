- **A sealed type's subtypes are drawn in the order its `permits` names them.** `any(…)` took
  them in the order `Class.getPermittedSubclasses()` gave, which Java doesn't promise, and the
  first is the simplest, so draws and shrinks rested on it. The order is now read from the class
  file, as javac wrote the `permits` clause, and a permitted subtype that can't be loaded is an
  error naming it, where it was left out unsaid (decision 84).
