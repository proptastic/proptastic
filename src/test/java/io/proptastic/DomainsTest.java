package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Choices;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Predicate;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

class DomainsTest {
  static <T> T at(Domain<T> domain, long... choices) {
    return new Source(Choices.replay(choices)).draw(domain);
  }

  /** Every random draw in 2,000 passes {@code holds}. */
  static <T> void always(Domain<T> domain, Predicate<T> holds) {
    var random = new SplittableRandom(3);
    for (int i = 0; i < 2_000; i++) {
      var value = new Source(Choices.random(random.split())).draw(domain);
      assertTrue(holds.test(value), () -> String.valueOf(value));
    }
  }

  @Test
  void choiceZeroIsTheSimplestValue() {
    assertEquals(0, at(integers()));
    assertEquals(5, at(integers().atLeast(5).atMost(10)));
    assertEquals(-5, at(integers().atLeast(-10).atMost(-5)));
    assertEquals(0L, at(longs()));
    assertEquals(0.0, at(doubles()));
    assertEquals(false, at(booleans()));
    assertEquals("", at(strings()));
    assertEquals("a", at(strings().nonEmpty()));
    assertEquals(List.of(), at(lists(integers())));
    assertEquals(Set.of(), at(sets(integers())));
    assertEquals(Map.of(), at(maps(strings(), integers())));
    assertEquals(Optional.empty(), at(optionals(integers())));
    assertEquals("x", at(elements("x", "y")));
  }

  @Test
  void largerChoicesMoveAwayFromZeroPositiveFirst() {
    var ints = integers().atLeast(-3).atMost(10);
    assertEquals(
        List.of(0, 1, -1, 2, -2, 3, -3, 4, 5, 10),
        LongStream.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 13).mapToObj(c -> at(ints, c)).toList());
  }

  @Test
  void theFullLongRangeReachesBothEnds() {
    assertEquals(Long.MAX_VALUE, at(longs(), -3L));
    assertEquals(Long.MIN_VALUE, at(longs(), -1L));
    assertEquals(Integer.MIN_VALUE, at(integers(), 0xffff_ffffL));
  }

  @Test
  void boundsMeanWhatTheySay() {
    always(integers().atLeast(1).atMost(3), x -> x >= 1 && x <= 3);
    always(integers().greaterThan(1).lessThan(3), x -> x == 2);
    always(longs().greaterThan(-1).atMost(0), x -> x == 0);
    always(doubles().atLeast(0).lessThan(1), x -> x >= 0 && x < 1);
    always(doubles().greaterThan(0).atMost(1e-300), x -> x > 0 && x <= 1e-300);
    assertThrows(IllegalArgumentException.class, () -> integers().atLeast(5).atMost(4));
    assertThrows(IllegalArgumentException.class, () -> integers().lessThan(Integer.MIN_VALUE));
    assertThrows(IllegalArgumentException.class, () -> integers().atLeast(0.5));
  }

  @Test
  void sizesReadEitherWay() {
    always(lists(integers()).ofSize(atLeast(2), atMost(4)), xs -> xs.size() >= 2 && xs.size() <= 4);
    always(lists(integers()).ofSize(atMost(3)), xs -> xs.size() <= 3);
    always(
        lists(integers()).ofSize(greaterThan(1), lessThan(4)),
        xs -> xs.size() >= 2 && xs.size() <= 3);
    always(lists(integers()).ofSize(3), xs -> xs.size() == 3);
    always(lists(integers()).nonEmpty(), xs -> !xs.isEmpty());
    always(sets(integers().atLeast(0).atMost(9)).ofSize(atLeast(5)), xs -> xs.size() >= 5);
    always(maps(integers(), booleans()).ofSize(atMost(2)), m -> m.size() <= 2);
    always(
        strings().ofLength(atLeast(1), atMost(3)),
        s -> {
          long n = s.codePoints().count();
          return n >= 1 && n <= 3;
        });
    always(strings().ofLength(atMost(2)), s -> s.codePoints().count() <= 2);
    assertThrows(
        IllegalArgumentException.class, () -> lists(integers()).ofSize(atLeast(5), atMost(4)));
  }

  @Test
  void codePointsStartWithLettersAndSkipSurrogates() {
    var one = strings().ofLength(1);
    assertEquals("a", at(one, 0));
    assertEquals("A", at(one, 26));
    always(
        one,
        s ->
            s.codePoints()
                .allMatch(p -> Character.isValidCodePoint(p) && !(p >= 0xD800 && p <= 0xDFFF)));
  }

  enum Side {
    BUY,
    SELL
  }

  record Order(int quantity, Side side, List<String> notes, Optional<Long> limit) {}

  record Positive(int n) {
    Positive {
      if (n <= 0) {
        throw new IllegalArgumentException("not positive");
      }
    }
  }

  @Test
  void anyBuildsRecordsComponentByComponent() {
    assertEquals(new Order(0, Side.BUY, List.of(), Optional.empty()), at(any(Order.class)));
    assertEquals(0, at(any(int.class)));
    always(any(Order.class), order -> order.notes() != null);
    // a compact constructor's refusal discards the try rather than failing it
    assertThrows(Source.Rejected.class, () -> at(any(Positive.class)));
    assertThrows(IllegalArgumentException.class, () -> any(Object.class));
  }

  sealed interface Shape permits Circle, Square {}

  record Circle(int r) implements Shape {}

  record Square(int side) implements Shape {}

  record Pair(int n, String s) {}

  @Test
  void customDomainsDrawInOrder() {
    Domain<Shape> shapes = oneOf(domain(integers(), Circle::new), domain(integers(), Square::new));
    assertEquals(new Circle(0), at(shapes));
    assertEquals(new Square(1), at(shapes, 1, 1));
    assertEquals("0!", at(integers().map(x -> x + "!")));
    always(integers().filter(x -> x % 2 == 0), x -> x % 2 == 0);
    assertThrows(Source.Rejected.class, () -> at(integers().filter(x -> false)));
    // one value decides the next one's domain: a size, then a list of that size
    always(
        integers()
            .atLeast(0)
            .atMost(5)
            .flatMap(n -> lists(booleans()).ofSize(n).map(xs -> List.of(n, xs.size()))),
        pair -> pair.get(0).equals(pair.get(1)));
    assertEquals(new Pair(0, ""), at(domain(integers(), strings(), Pair::new)));
    // the named form draws in the order written: the same value from the same choices
    Domain<Pair> named =
        domain(source -> new Pair(source.draw(integers()), source.draw(strings())));
    Domain<Pair> combined = domain(integers(), strings(), Pair::new);
    for (long seed = 0; seed < 200; seed++) {
      assertEquals(
          new Source(Choices.random(new SplittableRandom(seed))).draw(combined),
          new Source(Choices.random(new SplittableRandom(seed))).draw(named));
    }
    assertEquals(
        List.of(0, 0L, 0.0, false, "", List.of()),
        at(
            domain(
                integers(),
                longs(),
                doubles(),
                booleans(),
                strings(),
                lists(integers()),
                List::of)));
  }
}
