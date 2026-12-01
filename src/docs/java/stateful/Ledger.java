package stateful;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

// snippet: stateful-ledger
/** What each balance should be: the model the bank is checked against, a map written by hand. */
final class Ledger {
  private final Map<String, Long> balances = new LinkedHashMap<>();

  void deposit(String to, long amount) {
    balances.merge(to, amount, Long::sum);
  }

  void withdraw(String from, long amount) {
    if (balance(from) >= amount) {
      balances.merge(from, -amount, Long::sum);
    }
  }

  void transfer(String from, String to, long amount) {
    if (balance(from) >= amount) {
      balances.merge(from, -amount, Long::sum);
      balances.merge(to, amount, Long::sum);
    }
  }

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
// end snippet
