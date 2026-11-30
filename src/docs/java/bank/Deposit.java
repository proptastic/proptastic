package bank;

// snippet: deposit
record Deposit(String to, long amount) implements Operation {
  @Override
  public void applyTo(Bank bank) {
    bank.deposit(to, amount);
  }
}
// end snippet
