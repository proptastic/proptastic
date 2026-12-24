import static io.proptastic.Proptastic.*;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

/** A test two classes inherit: each has an id of its own. */
public abstract class Purses {
    @Test
    public void neverInDebt() {
        forAll(integers().atLeast(0)).check(amount -> assertTrue(amount >= 0));
    }
}
