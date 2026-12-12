- **A long list shrinks to the fewest items, in order.** A failure of many items could run out of
  its 2,000 runs part way: a basket that must reach 15,000 of prices up to 1,000 ended at about 36
  items in no order. It now shrinks to fifteen 1,000s, and twenty different numbers to 0 to 19. A
  size picked by `flatMap` shrinks with the list it sizes, what's left of a sum goes in one item,
  `[500, 1000]`, and a long text shrinks to plain letters. Most failures take about a third fewer
  runs. *Counterexamples change:* the same seed draws the same tries, but may shrink to a simpler
  input than it did.
