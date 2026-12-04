- **The agent switches at VarHandles, and says what it can't switch inside.** A lost update
  written through a `VarHandle` (`getVolatile`, then `setVolatile`) had no switch point, so
  `.threads(n)` passed it and claimed the bound searched. The agent now puts a point before each
  VarHandle access and fence, and before each `java.util.concurrent.locks` call it doesn't
  schedule itself, such as a `StampedLock`'s or `LockSupport`'s. Where the rewritten code defines
  a hidden class, makes a field handle or reaches a field by reflection, the next pass says so
  once, with a `!` line, as a race there can be missed (decision 65).
