package showcase;

/** Two accounts. Deposits always land; a withdrawal or transfer needs the money. */
final class Bank {
  /** An operation, as data: what it adds to the bank's total when the bank accepts it. */
  sealed interface Op {
    long amount();

    long change();
  }

  record Deposit(int to, long amount) implements Op {
    @Override
    public long change() {
      return amount;
    }
  }

  record Withdraw(int from, long amount) implements Op {
    @Override
    public long change() {
      return -amount;
    }
  }

  record Transfer(int from, int to, long amount) implements Op {
    @Override
    public long change() {
      return 0;
    }
  }

  private final long[] balances;

  Bank(long a, long b) {
    balances = new long[] {a, b};
  }

  /** Whether the bank accepted {@code op}. */
  boolean apply(Op op) {
    if (op instanceof Deposit d) {
      balances[d.to()] += d.amount();
      return true;
    }
    int from = op instanceof Withdraw w ? w.from() : ((Transfer) op).from();
    if (balances[from] < op.amount()) {
      return false;
    }
    balances[from] -= op.amount();
    if (op instanceof Transfer t) {
      balances[t.to()] += op.amount();
    }
    return true;
  }

  long total() {
    return balances[0] + balances[1];
  }
}
