package patterns;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/patterns/metamorphic.mdx. */
class MetamorphicTest {
  @Tag("failing")
  // snippet: metamorphic
  @Test
  void aHeavierParcelNeverCostsLess() {
    var weights = integers().atLeast(1).atMost(10_000);
    forAll(weights, weights)
        .check(
            (weightInGrams, extraGrams) -> {
              int lighter = Shipping.costInCents(weightInGrams);
              int heavier = Shipping.costInCents(weightInGrams + extraGrams);

              var message = "the heavier parcel costs " + heavier;
              assertTrue(heavier >= lighter, message);
            });
  }

  // end snippet
}
