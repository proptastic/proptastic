import static io.proptastic.Proptastic.*

import spock.lang.Specification

/** A feature two specs inherit: each has an id of its own. */
abstract class Purses extends Specification {
    def "neverInDebt"() {
        expect:
        forAll(integers().atLeast(0)).check { amount -> assert amount >= 0 }
    }
}
