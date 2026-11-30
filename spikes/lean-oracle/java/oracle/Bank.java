package oracle;

import java.util.LinkedHashMap;
import java.util.Map;

/** The docs' bank: accounts by name, in cents. A transfer the payer can't afford does nothing. */
final class Bank implements Ledger {
  private final Map<String, Long> balances = new LinkedHashMap<>();

  @Override
  public void open(String name, long balance) {
    balances.put(name, balance);
  }

  long balance(String name) {
    return balances.getOrDefault(name, 0L);
  }

  @Override
  public void transfer(String from, String to, long amount) {
    if (balance(from) >= amount) {
      balances.merge(from, -amount, Long::sum);
      balances.merge(to, amount, Long::sum);
    }
  }

  @Override
  public Map<String, Long> balances() {
    return new LinkedHashMap<>(balances);
  }
}
