package bank;

import java.util.LinkedHashMap;
import java.util.Map;

/** Accounts by name, in cents. A withdrawal or a transfer the payer can't afford does nothing. */
final class Bank {
  private final Map<String, Long> balances = new LinkedHashMap<>();

  void open(String name, long balance) {
    balances.put(name, balance);
  }

  long balance(String name) {
    return balances.getOrDefault(name, 0L);
  }

  void deposit(String to, long amount) {
    balances.merge(to, amount, Long::sum);
  }

  void withdraw(String from, long amount) {
    if (balance(from) >= amount) {
      balances.merge(from, -amount, Long::sum);
    }
  }

  // snippet: transfer
  void transfer(String from, String to, long amount) {
    if (balance(from) >= amount) {
      balances.merge(from, -amount, Long::sum);
      balances.merge(to, amount, Long::sum);
    }
  }

  // end snippet

  long total() {
    return balances.values().stream().mapToLong(Long::longValue).sum();
  }
}
