package stateful;

import java.util.LinkedHashMap;
import java.util.Map;

// snippet: stateful-numbered-bank
/**
 * A bank whose accounts are opened as they're needed, each with a
 * number of its own: a transfer reads both balances before it writes
 * either, so a transfer to the same account pays it twice.
 */
final class NumberedBank {
  private final Map<Long, Long> balances = new LinkedHashMap<>();
  private long next = 1;

  long open() {
    var number = next++;
    balances.put(number, 0L);
    return number;
  }

  void deposit(long account, long amount) {
    balances.merge(account, amount, Long::sum);
  }

  void transfer(long from, long to, long amount) {
    long fromBalance = balances.getOrDefault(from, 0L);
    long toBalance = balances.getOrDefault(to, 0L);
    if (fromBalance >= amount) {
      balances.put(from, fromBalance - amount);
      balances.put(to, toBalance + amount);
    }
  }

  /** Closes the account, paying out what's in it. */
  long close(long account) {
    var paid = balances.getOrDefault(account, 0L);
    balances.remove(account);
    return paid;
  }

  // end snippet

  long total() {
    return balances.values().stream().mapToLong(Long::longValue).sum();
  }
}
