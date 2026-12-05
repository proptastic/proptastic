package following.fixed;

// snippet: following-batched-counter-fixed
/** Counts, adding increments to the total four at a time. */
final class BatchedCounter {
  private long total;
  private int pending;

  void increment() {
    pending = pending + 1;
    if (pending == 4) {
      total = total + pending;
      pending = 0;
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
