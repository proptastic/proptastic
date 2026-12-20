package io.proptastic.kotlin

import io.proptastic.Proptastic.forAll
import io.proptastic.Proptastic.integers
import io.proptastic.Proptastic.lists
import io.proptastic.core.PropertyFailure
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** A Kotlin test's failure leads with its line, read from the .kt file (decision 191). */
class KotlinSourceLineTest {
    @Test
    fun aFailureLeadsWithTheKotlinLineItCameFrom() {
        val failure =
            assertThrows<PropertyFailure> {
                forAll(lists(integers()))
                    .seed(0x5eed)
                    .check { xs -> assertThat(xs.toSet()).hasSameSizeAs(xs) }
            }
        val lines = failure.message!!.lines()
        assertThat(lines[0])
            .matches("↳ assertThat\\(xs.toSet\\(\\)\\).hasSameSizeAs\\(xs\\)   KotlinSourceLineTest.kt:\\d+")
        assertThat(lines[1]).isEqualTo("Actual and expected should have same size but actual size is:")
    }

    @Test
    fun aClosureWithItIsReadFromInsideIt() {
        val failure =
            assertThrows<PropertyFailure> {
                forAll(lists(integers())).seed(0x5eed).check { assertThat(it).hasSizeLessThan(1) }
            }
        assertThat(failure.message!!.lines()[0])
            .matches("↳ assertThat\\(it\\).hasSizeLessThan\\(1\\)   KotlinSourceLineTest.kt:\\d+")
    }
}
