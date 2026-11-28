package bank;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The bank, keeping one percent of each transfer in an account of its own. Its bug: it charges the
 * fee rounded down and keeps it rounded to the nearest cent.
 */
final class BankWithAFee {
  private final Map<String, Long> balances = new LinkedHashMap<>();

  void open(String name, long balance) {
    balances.put(name, balance);
  }

  long balance(String name) {
    return balances.getOrDefault(name, 0L);
  }

  // snippet: transfer-with-a-fee
  void transfer(String from, String to, long amount) {
    long charged = amount + amount / 100;
    if (balance(from) >= charged) {
      balances.merge(from, -charged, Long::sum);
      balances.merge(to, amount, Long::sum);
      balances.merge("fees", Math.round(amount / 100.0), Long::sum);
    }
  }

  // end snippet

  long total() {
    return balances.values().stream().mapToLong(Long::longValue).sum();
  }
}
