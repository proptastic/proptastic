package stateful;

// snippet: stateful-branch
/** The bank under test, and what it should hold: paid in, less paid out. */
final class Branch {
  final NumberedBank bank = new NumberedBank();
  private long held;

  void deposit(long account, long amount) {
    bank.deposit(account, amount);
    held += amount;
  }

  void transfer(long from, long to, long amount) {
    bank.transfer(from, to, amount);
  }

  void close(long account) {
    held -= bank.close(account);
  }

  boolean moneyIsConserved() {
    return bank.total() == held;
  }

  @Override
  public String toString() {
    return "holds " + bank.total() + ", should hold " + held;
  }
}
// end snippet
