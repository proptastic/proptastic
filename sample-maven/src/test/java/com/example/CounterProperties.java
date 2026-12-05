package com.example;

import static com.example.CountingStep.add;
import static com.example.CountingStep.reset;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;

import org.junit.jupiter.api.Test;

/** Steps @StepBuilder generated, compiled by Maven with proptastic as an annotation processor. */
class CounterProperties {
  /** A counter that never goes below zero. */
  static final class Counter implements Counting {
    private long count;

    @Override
    public void add(int amount) {
      count += amount;
    }

    @Override
    public void reset() {
      count = 0;
    }
  }

  @Test
  void aCounterOfAdditionsNeverGoesBelowZero() {
    forAll(
            CountingSteps.steps(Counter::new)
                .add(integers().atLeast(0).atMost(10))
                .reset()
                .invariant("never below zero", counter -> counter.count >= 0))
        .example(add(3), reset())
        .check();
  }
}
