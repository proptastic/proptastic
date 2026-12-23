package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The search for an order of the threads' steps, one at a time, that gives what they saw, run on
 * steps laid out by hand on the schedule's clock, so no thread runs.
 */
class LinearizerTest {
  /** An account the steps withdraw from, starting at 100. */
  static final class Account {
    private long balance = 100;

    boolean withdraw(long amount) {
      if (balance < amount) {
        return false;
      }
      balance -= amount;
      return true;
    }

    @Override
    public String toString() {
      return "balance " + balance;
    }
  }

  private static final Script<Account> SCRIPT =
      steps(Account::new)
          .step("withdraw", longs(), (account, amount) -> record(account.withdraw(amount)))
          .script();

  /** `withdraw(amount) → answer` on `thread`, begun at `began`, ended once every step had begun. */
  private static Schedule.Call withdraw(int thread, long amount, int began, boolean answer) {
    return new Schedule.Call(
        thread, new Script.Drawn(0, List.of(amount)), began, 10 + began, Outcome.answer(answer));
  }

  /**
   * Three steps at once: 100 refused, and 50 and 60 both paid, which no order gives. Taking 100
   * first stops at once; 50 then 100 fits two before 60 is refused, and so does 60 then 100 before
   * 50 is; 50 then 60, or 60 then 50, fits one. The closest is the first that got furthest.
   */
  @Test
  void theClosestOrderIsTheFirstThatGotFurthest() throws Throwable {
    var hundred = withdraw(0, 100, 0, false);
    var fifty = withdraw(1, 50, 1, true);
    var sixty = withdraw(2, 60, 2, true);
    var linearizer =
        new Linearizer<>(SCRIPT, List.of(), List.of(hundred, fifty, sixty), new Account());
    assertEquals(
        new Linearizer.Closest(
            List.of("withdraw(50) → true", "withdraw(100) → false"), sixty, "false", null),
        linearizer.check().orElseThrow());
  }
}
