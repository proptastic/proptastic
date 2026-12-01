package walkthrough;

// snippet: walkthrough-reservation
/** An order of {@code quantity} at a desk holding {@code position} and {@code reserved}. */
record Reservation(long position, long reserved, long quantity, long limit) {}
// end snippet
