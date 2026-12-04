- **Shrinking goes all the way once the JIT throws without a trace.** After HotSpot compiled a line
  that threw a null pointer, an index out of bounds or another of its own exceptions often, it
  threw one made in advance, with no message or stack, which shrinking took for another bug: the
  counterexample came out half-shrunk, and different from run to run. Such a failure is now the
  same bug as any of its type, so no `-XX:-OmitStackTraceInFastThrow` is needed.
