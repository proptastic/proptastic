package following;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.step;
import static io.proptastic.Proptastic.steps;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Steps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class BatchedCounterTest {
  // snippet: following-examples
  @Test
  void countsUpToThree() {
    var counter = new BatchedCounter();
    counter.increment();
    counter.increment();
    counter.increment();
    assertEquals(3, counter.get());
  }

  // end snippet

  // snippet: following-counting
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

  // end snippet

  // snippet: following-steps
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

  // end snippet

  // snippet: following-check
  @Test
  @Tag("failing")
  void theCounterFollowsItsModel() {
    forAll(counting()).check();
  }

  // end snippet

  // snippet: following-pinned
  @Test
  @Tag("failing")
  void theCounterFollowsItsModelPinned() {
    var increment = step("increment");
    forAll(counting())
        .example(increment, increment, increment, increment) // the run it found
        .check();
  }
  // end snippet
}
