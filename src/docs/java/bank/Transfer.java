package bank;

// snippet: transfer-record
record Transfer(String from, String to, long amount) implements Operation {
  @Override
  public void applyTo(Bank bank) {
    bank.transfer(from, to, amount);
  }
}
// end snippet
