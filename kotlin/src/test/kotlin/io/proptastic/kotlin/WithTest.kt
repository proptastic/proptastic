package io.proptastic.kotlin

import io.proptastic.Domain
import io.proptastic.Proptastic.any
import io.proptastic.Proptastic.elements
import io.proptastic.Proptastic.forAll
import io.proptastic.Proptastic.integers
import io.proptastic.Proptastic.longs
import io.proptastic.with
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

data class Line(
    val sku: String,
    val quantity: Long,
)

data class Order(
    val customer: String,
    val priority: Int,
    val lines: List<Line>,
) {
    val size: Int get() = lines.size
}

class WithTest {
    // snippet: kotlin-orders
    fun orders(): Domain<Order> =
        any(Order::class.java)
            .with(Order::customer, elements("ada", "grace"))
            .with(Line::quantity, longs().atLeast(1).atMost(9))
    // end snippet

    // seeded, so what the tests count of the draws is the same on every build
    private fun drawn(): List<Order> {
        val drawn = mutableListOf<Order>()
        forAll(orders()).tries(300).seed(0x5eedL).check { drawn.add(it) }
        return drawn
    }

    @Test
    fun aPropertyIsDrawnFromItsOwnDomainHoweverDeep() {
        val orders = drawn()
        assertThat(orders).allMatch { it.customer == "ada" || it.customer == "grace" }
        assertThat(orders.flatMap { it.lines }).isNotEmpty().allMatch { it.quantity in 1..9 }
    }

    @Test
    fun theOtherPropertiesAreDrawnByTheirTypes() {
        assertThat(drawn().map { it.priority }.distinct().size).isGreaterThan(10)
    }

    @Test
    fun aPropertyNotOfADataClassIsRefused() {
        assertThatThrownBy { any(Order::class.java).with(String::length, integers()) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("String.length isn't one")
    }

    @Test
    fun aDataClassTheTypeNeverHoldsIsRefused() {
        assertThatThrownBy { any(Order::class.java).with(Pair<Int, Int>::first, integers()) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("is never drawn")
    }

    @Test
    fun aPropertyOutsideThePrimaryConstructorIsRefused() {
        assertThatThrownBy { any(Order::class.java).with(Order::size, integers()) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Order.size isn't one")
    }
}
