package cheatsheet;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** A bank that lets an account go below zero: its withdraw never checks the balance. */
final class Bank implements Banking {
  private final Map<Long, Long> balances = new HashMap<>();

  @Override
  public long open() {
    long account = balances.size() + 1L;
    balances.put(account, 0L);
    return account;
  }

  @Override
  public void deposit(long account, long amount) {
    balances.merge(account, amount, Long::sum);
  }

  @Override
  public void withdraw(long account, long amount) {
    balances.merge(account, -amount, Long::sum);
  }

  /** Whether every balance is zero or more. */
  boolean noneBelowZero() {
    return balances.values().stream().allMatch(balance -> balance >= 0);
  }

  /** The balances, {@code account 1 holds -1}: what a failure shows after its last step. */
  @Override
  public String toString() {
    return balances.entrySet().stream()
        .map(account -> "account " + account.getKey() + " holds " + account.getValue())
        .collect(Collectors.joining(", "));
  }
}
