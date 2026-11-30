package oracle;

import java.util.Map;

/** What the property needs of a bank: open accounts, make a transfer, read the balances. */
interface Ledger {
  void open(String name, long balance);

  void transfer(String from, String to, long amount);

  Map<String, Long> balances();
}
