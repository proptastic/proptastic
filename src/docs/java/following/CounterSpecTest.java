package following;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.spec;
import static io.proptastic.Proptastic.steps;

import io.proptastic.Spec;
import io.proptastic.Steps;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The batching counter, following its TLA+ spec, models/tla/Counter.tla, after every step. */
class CounterSpecTest {
  // snippet: counter-spec-steps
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

  // end snippet

  // snippet: counter-spec-follows
  @Test
  @Tag("failing")
  void theCounterFollowsItsSpec() {
    forAll(counting()).follows(counter());
  }

  // end snippet

  // snippet: big-counter-follows
  /** The same spec, counting to a million: no graph, so TLC judges the steps. */
  static Spec<BatchedCounter> bigCounter() {
    Predicate<BatchedCounter> withinMax = counter -> counter.get() <= 1_000_000;
    return spec("BigCounter", CounterSpecTest::state, withinMax);
  }

  @Test
  @Tag("failing")
  void theCounterFollowsItsSpecPastTheGraph() {
    forAll(counting()).follows(bigCounter());
  }
  // end snippet
}
