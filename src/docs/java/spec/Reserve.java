package spec;

import io.proptastic.StepBuilder;

// snippet: spec-actions
/**
 * Spec Reserve's actions, as the test takes them: each method is one,
 * named for it, on an order.
 */
@StepBuilder
interface Reserve {
  void reserve(String order);

  void execute(String order);

  void crash(String order);

  void expire(String order);
}
// end snippet
