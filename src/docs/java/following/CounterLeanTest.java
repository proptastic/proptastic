package following;

import static io.proptastic.Proptastic.any;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.lean;
import static io.proptastic.Proptastic.lists;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The batching counter, following its Lean model, models/lean/Counter.lean. */
class CounterLeanTest {
  // snippet: counter-lean-ops
  /** What a test does to the counter, as the Lean model's {@code Op} reads it. */
  enum Op {
    INCREMENT,
    RESET
  }

  /** The count after each operation, as the counter says it. */
  static List<Long> counts(List<Op> ops) {
    var counter = new BatchedCounter();
    var counts = new ArrayList<Long>();
    for (var op : ops) {
      if (op == Op.INCREMENT) {
        counter.increment();
      } else {
        counter.reset();
      }
      counts.add(counter.get());
    }
    return counts;
  }

  // end snippet

  // snippet: counter-lean-follows
  @Test
  @Tag("failing")
  void theCounterFollowsItsLeanModel() {
    var ops = lists(any(Op.class));
    forAll(ops).follows(lean("Counter"), CounterLeanTest::counts);
  }
  // end snippet
}
