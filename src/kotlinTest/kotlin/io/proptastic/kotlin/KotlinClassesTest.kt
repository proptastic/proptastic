package io.proptastic.kotlin

import io.proptastic.Proptastic.any
import io.proptastic.Proptastic.forAll
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** A trade, as a Kotlin data class: drawn through its primary constructor. */
data class Trade(
    val symbol: String,
    val quantity: Int,
    val lines: List<Line>,
)

data class Line(
    val sku: String,
    val quantity: Long,
)

/** A shape, as a sealed class of an object and two data classes. */
sealed class Shape {
    object Empty : Shape()

    data class Square(
        val side: Int,
    ) : Shape()

    data class Pair(
        val left: Shape,
        val right: Shape,
    ) : Shape()
}

/** A sealed interface, as Kotlin writes one. */
sealed interface Order

data class Market(
    val quantity: Int,
) : Order

data class Limit(
    val quantity: Int,
    val limitInCents: Int,
) : Order

class KotlinClassesTest {
    private fun <T : Any> drawn(type: Class<T>): List<T> {
        val drawn = mutableListOf<T>()
        forAll(any(type))
            .tries(500)
            .allow("nondeterministic", "counts its checks")
            .check { drawn.add(it) }
        return drawn
    }

    @Test
    fun aDataClassIsDrawnThroughItsPrimaryConstructor() {
        val trades = drawn(Trade::class.java)
        assertThat(trades).hasSize(500)
        assertThat(trades).anyMatch { it.lines.isNotEmpty() }
    }

    @Test
    fun aSealedClassIsItsObjectAndItsDataClassesAndEnds() {
        val shapes = drawn(Shape::class.java)
        assertThat(shapes).contains(Shape.Empty)
        assertThat(shapes).anyMatch { it is Shape.Square }
        assertThat(shapes).anyMatch { it is Shape.Pair }
    }

    @Test
    fun aSealedInterfaceIsEachOfItsDataClasses() {
        val orders = drawn(Order::class.java)
        assertThat(orders).anyMatch { it is Market }
        assertThat(orders).anyMatch { it is Limit }
    }
}
