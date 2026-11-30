package oracle;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The bank with a planted bug: it reads both balances before writing either, so when someone pays
 * themselves the second write wins and the money is made out of nothing.
 */
final class BankThatPaysItself implements Ledger {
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
    long payerHas = balance(from);
    long payeeHas = balance(to);
    if (payerHas >= amount) {
      balances.put(from, payerHas - amount);
      balances.put(to, payeeHas + amount);
    }
  }

  @Override
  public Map<String, Long> balances() {
    return new LinkedHashMap<>(balances);
  }
}
