package bank;

// snippet: withdrawal
record Withdrawal(String from, long amount) implements Operation {
  @Override
  public void applyTo(Bank bank) {
    bank.withdraw(from, amount);
  }
}
// end snippet
