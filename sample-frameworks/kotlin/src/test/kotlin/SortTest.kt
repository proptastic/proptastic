// snippet: kotlin-test
import io.proptastic.Proptastic.forAll
import io.proptastic.Proptastic.integers
import io.proptastic.Proptastic.lists
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SortTest {
    @Test
    fun sortKeepsSize() {
        forAll(lists(integers())).check { xs ->
            assertEquals(xs.size, sort(xs).size)
        }
    }
}

/** A sort with a bug: a set drops repeated values. */
fun sort(xs: List<Int>): List<Int> = xs.toSortedSet().toList()
// end snippet
