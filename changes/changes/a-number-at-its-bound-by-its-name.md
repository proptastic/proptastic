- **A number at its type's bound reads as the bound's name.** An `int` or a `long` at its largest
  or least value, or 99 or fewer from it, prints as Java names it, `Integer.MAX_VALUE`,
  `Long.MIN_VALUE + 2`, on the counterexample line and the pin line alike, where it printed
  `2147483647`. One within one of a power of two from 2^17 prints in hex, its digits in fours:
  a `long` of 2^32 − 1 is `0xFFFF_FFFF`, pinned as `0xFFFF_FFFFL`. A number of five digits or
  fewer prints as before, and an event's `values` keep every number in decimal. The pin line
  still compiles to the value that failed. What a seed draws is unchanged (decision 188).
