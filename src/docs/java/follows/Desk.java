package follows;

// snippet: follows-desk
/**
 * A trading desk's decision: whether an order fits beside what's held,
 * within the limit.
 */
final class Desk {
  static boolean canExecute(long held, long quantity, long limit) {
    return held + quantity < limit;
  }
}
// end snippet
