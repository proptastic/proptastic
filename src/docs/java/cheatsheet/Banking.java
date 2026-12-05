package cheatsheet;

import io.proptastic.Handle;
import io.proptastic.StepBuilder;

// snippet: cheatsheet-step-builder
@StepBuilder
interface Banking {
  @Handle("account")
  long open();

  void deposit(@Handle("account") long account, long amount);

  void withdraw(@Handle("account") long account, long amount);
}
// end snippet
