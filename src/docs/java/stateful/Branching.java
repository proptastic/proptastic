package stateful;

import io.proptastic.Handle;
import io.proptastic.StepBuilder;

// snippet: stateful-branching
/** A branch's steps: open keeps an account, the others draw one. */
@StepBuilder
interface Branching {
  @Handle("account")
  long open();

  void deposit(@Handle("account") long account, long amount);

  void transfer(
      @Handle("account") long from,
      @Handle("account") long to, // perhaps the same account
      long amount);
}
// end snippet
