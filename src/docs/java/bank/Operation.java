package bank;

// snippet: operation
/** One thing a customer asks the bank to do. */
sealed interface Operation permits Deposit, Withdrawal, Transfer {
  void applyTo(Bank bank);
}
// end snippet
