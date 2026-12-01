package tla;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The docs' bank with transfers that settle later: a transfer leaves the payer at once and is in
 * flight until {@code settle()} credits the oldest one. Its kinds plant the spike's bugs.
 */
class SettlingBank {
  /** Which bank: the docs' own, or one with a bug planted. */
  enum Kind {
    RIGHT,
    /** Withdrawal checks what was ever paid in, not what's there. */
    LEAKY,
    /** Settling credits the payee but leaves the transfer in flight, so it settles again. */
    SETTLES_TWICE
  }

  /** A transfer in flight. */
  record Pending(String to, long amount) {}

  final Map<String, Long> balances = new LinkedHashMap<>();
  final Deque<Pending> pending = new ArrayDeque<>();
  private final Map<String, Long> paidIn = new LinkedHashMap<>();
  private final Kind kind;

  SettlingBank(Kind kind) {
    this.kind = kind;
    balances.put("alice", 0L);
    balances.put("bob", 0L);
  }

  long balance(String name) {
    return balances.getOrDefault(name, 0L);
  }

  void deposit(String to, long amount) {
    balances.merge(to, amount, Long::sum);
    paidIn.merge(to, amount, Long::sum);
  }

  void withdraw(String from, long amount) {
    long available = kind == Kind.LEAKY ? paidIn.getOrDefault(from, 0L) : balance(from);
    if (available >= amount) {
      balances.merge(from, -amount, Long::sum);
      paidIn.merge(from, -amount, Long::sum);
    }
  }

  void transfer(String from, String to, long amount) {
    if (balance(from) >= amount) {
      balances.merge(from, -amount, Long::sum);
      pending.addLast(new Pending(to, amount));
    }
  }

  void settle() {
    var oldest = kind == Kind.SETTLES_TWICE ? pending.peekFirst() : pending.pollFirst();
    if (oldest != null) {
      balances.merge(oldest.to(), oldest.amount(), Long::sum);
    }
  }
}
