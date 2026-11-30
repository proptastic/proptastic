package io.proptastic;

import static io.proptastic.DomainsTest.always;
import static io.proptastic.DomainsTest.at;
import static io.proptastic.Proptastic.any;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/**
 * Kotlin's classes by type, written here as Kotlin compiles them: {@code data class Trade(val
 * symbol: String, val quantity: Int)} is a final class marked {@code @kotlin.Metadata} with {@code
 * component1()}, {@code component2()} and a constructor of both; {@code object Empty} is a class
 * with a static {@code INSTANCE} of itself.
 */
class KotlinTest {
  @kotlin.Metadata
  static final class Trade {
    private final String symbol;
    private final int quantity;

    Trade(String symbol, int quantity) {
      this.symbol = symbol;
      this.quantity = quantity;
    }

    public String component1() {
      return symbol;
    }

    public int component2() {
      return quantity;
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof Trade trade
          && trade.symbol.equals(symbol)
          && trade.quantity == quantity;
    }

    @Override
    public int hashCode() {
      return Objects.hash(symbol, quantity);
    }
  }

  /** {@code data class Basket(val trades: List<Trade>)}. */
  @kotlin.Metadata
  static final class Basket {
    private final List<Trade> trades;

    Basket(List<Trade> trades) {
      this.trades = trades;
    }

    public List<Trade> component1() {
      return trades;
    }
  }

  /**
   * {@code sealed class Shape}, with {@code object Empty} and {@code data class Box(val side:
   * Int)}.
   */
  @kotlin.Metadata
  abstract static sealed class Shape permits Empty, Box {}

  @kotlin.Metadata
  static final class Empty extends Shape {
    public static final Empty INSTANCE = new Empty();

    private Empty() {}
  }

  @kotlin.Metadata
  static final class Box extends Shape {
    private final int side;

    Box(int side) {
      this.side = side;
    }

    public int component1() {
      return side;
    }
  }

  /** {@code data class Loop(val value: Int, val next: Loop)}, which no draw could end. */
  @kotlin.Metadata
  static final class Loop {
    Loop(int value, Loop next) {}

    public int component1() {
      return 0;
    }

    public Loop component2() {
      return this;
    }
  }

  /** The same shape, written in Java: not Kotlin's, so not drawn by type. */
  static final class Plain {
    Plain(int value) {}

    public int component1() {
      return 0;
    }
  }

  @Test
  void aDataClassIsDrawnComponentByComponentThroughItsConstructor() {
    assertEquals(new Trade("", 0), at(any(Trade.class)));
    always(any(Basket.class), basket -> basket.component1().stream().allMatch(Objects::nonNull));
  }

  @Test
  void aSealedClassOfAnObjectAndADataClassIsEither() {
    assertSame(Empty.INSTANCE, at(any(Shape.class)));
    always(any(Shape.class), shape -> shape == Empty.INSTANCE || shape instanceof Box);
    assertThat(draws(any(Shape.class))).anyMatch(Box.class::isInstance);
  }

  @Test
  void aDataClassThatHoldsItselfOrAJavaClassIsRefused() {
    var loop = assertThrows(IllegalArgumentException.class, () -> any(Loop.class));
    assertThat(loop.getMessage()).contains("Loop.component2 is a Loop, which holds itself");
    var plain = assertThrows(IllegalArgumentException.class, () -> any(Plain.class));
    assertThat(plain.getMessage()).contains("a Kotlin data class can be drawn by type");
  }

  private static <T> List<T> draws(Domain<T> domain) {
    var random = new SplittableRandom(7);
    var out = new ArrayList<T>();
    for (int i = 0; i < 200; i++) {
      out.add(new Source(Choices.random(random.split())).draw(domain));
    }
    return out;
  }
}
