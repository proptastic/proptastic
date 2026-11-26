- **Shrinking keeps the bug it found.** A smaller input is kept only when it fails the same way:
  the same exception type, and the same place in the test or a message of the same shape. A
  property with two bugs used to slide from one to the other, so its report could show an input
  for a failure that never happened: a round trip that returned the wrong value was reported as
  the `NumberFormatException` a simpler input throws.
