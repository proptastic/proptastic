package following.fixed;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.spec;
import static io.proptastic.Proptastic.steps;

import io.proptastic.Spec;
import io.proptastic.Steps;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The fixed counter, following its TLA+ spec, models/tla/Counter.tla, after every step. */
class CounterSpecTest {
  static Steps<BatchedCounter> counting() {
    return steps(BatchedCounter::new)
        .step("increment", BatchedCounter::increment)
        .step("reset", BatchedCounter::reset);
  }

  /** The spec: its variable i is the counter's get(), checked up to Max. */
  static Spec<BatchedCounter> counter() {
    return spec("Counter", CounterSpecTest::state, CounterSpecTest::withinMax);
  }

  static Map<String, Long> state(BatchedCounter counter) {
    return Map.of("i", counter.get());
  }

  static boolean withinMax(BatchedCounter counter) {
    return counter.get() <= 8;
  }

  @Test
  void theCounterFollowsItsSpec() {
    forAll(counting()).follows(counter());
  }
}
