package stateful;

import io.proptastic.StepBuilder;

// snippet: stateful-banking
/** The steps a bank takes: each method is one, named as it is. */
@StepBuilder
interface Banking {
  void deposit(String to, long amount);

  void withdraw(String from, long amount);

  void transfer(String from, String to, long amount);
}
// end snippet
