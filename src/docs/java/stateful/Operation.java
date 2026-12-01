package stateful;

// snippet: stateful-operation
/**
 * One thing a customer asks the bank to do, done on the bank and its
 * model alike.
 */
sealed interface Operation {
  void applyTo(Accounts accounts);

  record Deposit(String to, long amount) implements Operation {
    @Override
    public void applyTo(Accounts accounts) {
      accounts.deposit(to, amount);
    }
  }

  record Withdrawal(String from, long amount) implements Operation {
    @Override
    public void applyTo(Accounts accounts) {
      accounts.withdraw(from, amount);
    }
  }

  record Transfer(String from, String to, long amount) implements Operation {
    @Override
    public void applyTo(Accounts accounts) {
      accounts.transfer(from, to, amount);
    }
  }
}
// end snippet
