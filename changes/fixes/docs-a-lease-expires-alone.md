- **Docs: a dead worker's lease expires alone.** The trading floor's `expire` moved the one clock
  on, so it expired every live lease too, where the spec's `Expire(o)` expires one; the docs'
  constants allow one approved order at a time, so the graph couldn't show it, and following the
  spec by TLC traces at larger constants did. Time now passes only once no live worker holds a
  lease, `.when(TradingFloor::noLiveLease)`, and the pages say why.
