package following.fixed;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.steps;

import io.proptastic.Steps;
import org.junit.jupiter.api.Test;

/** The same property on the fixed counter, which passes. */
class FixedCounterTest {
  /** The counter and its model, side by side. */
  static final class Counting {
    final BatchedCounter counter = new BatchedCounter();
    long i; // the model: how many increments since the last reset

    boolean agree() {
      return counter.get() == i;
    }

    @Override
    public String toString() {
      return "get() = " + counter.get() + ", model i = " + i;
    }
  }

  static Steps<Counting> counting() {
    return steps(Counting::new)
        .step(
            "increment",
            counting -> {
              counting.counter.increment();
              counting.i = counting.i + 1;
            })
        .step(
            "reset",
            counting -> {
              counting.counter.reset();
              counting.i = 0;
            })
        .invariant("get() is the model's i", Counting::agree);
  }

  @Test
  void theCounterFollowsItsModel() {
    forAll(counting()).check();
  }
}
