package following;

// snippet: following-batched-counter
/** Counts, adding increments to the total four at a time. */
final class BatchedCounter {
  private long total;
  private int pending;

  void increment() {
    pending = pending + 1;
    if (pending == 4) {
      pending = 0;
      total = total + pending;
    }
  }

  void reset() {
    total = 0;
    pending = 0;
  }

  long get() {
    return total + pending;
  }
}
// end snippet
