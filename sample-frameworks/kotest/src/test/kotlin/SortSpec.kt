// snippet: kotest-test
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.proptastic.Proptastic.forAll
import io.proptastic.Proptastic.integers
import io.proptastic.Proptastic.lists

class SortSpec :
    StringSpec({
        "sort keeps the size" {
            forAll(lists(integers())).check { xs ->
                sort(xs).size shouldBe xs.size
            }
        }
    })

/** A sort with a bug: a set drops repeated values. */
fun sort(xs: List<Int>): List<Int> = xs.toSortedSet().toList()
// end snippet
