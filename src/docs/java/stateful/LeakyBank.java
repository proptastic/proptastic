package stateful;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

// snippet: stateful-leaky-bank
/**
 * A bank whose withdrawal checks what was ever paid in, not what's
 * there: after a transfer out, a withdrawal can pay out money the
 * account no longer has.
 */
final class LeakyBank {
  private final Map<String, Long> balances = new LinkedHashMap<>();
  private final Map<String, Long> paidIn = new LinkedHashMap<>();

  void deposit(String to, long amount) {
    balances.merge(to, amount, Long::sum);
    paidIn.merge(to, amount, Long::sum);
  }

  void withdraw(String from, long amount) {
    if (paidIn.getOrDefault(from, 0L) >= amount) {
      balances.merge(from, -amount, Long::sum);
      paidIn.merge(from, -amount, Long::sum);
    }
  }

  void transfer(String from, String to, long amount) {
    if (balance(from) >= amount) {
      balances.merge(from, -amount, Long::sum);
      balances.merge(to, amount, Long::sum);
    }
  }

  // end snippet
  long balance(String name) {
    return balances.getOrDefault(name, 0L);
  }

  long total() {
    return balances.values().stream().mapToLong(Long::longValue).sum();
  }

  Map<String, Long> balances() {
    return Collections.unmodifiableMap(new LinkedHashMap<>(balances));
  }
}
