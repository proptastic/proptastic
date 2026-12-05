- **The agent switches at array elements.** A lost update on an element of a final array,
  `counts[0]++` on a `final int[]`, had no switch point, as the field holding the array is never
  written, so `.threads(n)` passed it and claimed the bound searched. The agent now puts a point
  before each read and write of an array's element, `paused before it writes an element of
  int[]`, bar the stores that fill an array the method has only just made, an initializer's or a
  varargs call's, and none in a constructor (decision 65).
