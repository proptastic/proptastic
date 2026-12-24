import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** A test two classes inherit: each has an id of its own. */
abstract class Purses {
    @Test
    void neverInDebt() {
        forAll(integers().atLeast(0)).check(amount -> assertTrue(amount >= 0));
    }
}
