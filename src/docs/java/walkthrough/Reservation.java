package walkthrough;

// snippet: walkthrough-reservation
/**
 * An order of {@code quantity} at a desk holding {@code position} and
 * {@code reserved}.
 */
record Reservation(long position, long reserved, long quantity, long limit) {
  /** What the order is checked beside: the position and every reservation. */
  long held() {
    return position + reserved;
  }
}
// end snippet
