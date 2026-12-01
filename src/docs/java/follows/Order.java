package follows;

// snippet: follows-order
/**
 * An order of {@code quantity} at a desk holding {@code held}, with its
 * {@code limit}.
 */
record Order(long held, long quantity, long limit) {}
// end snippet
