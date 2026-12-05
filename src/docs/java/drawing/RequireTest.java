package drawing;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/concepts/how-values-are-drawn.mdx: cover, which fails a run that rarely draws what it must. */
class RequireTest {
  static int total(List<Integer> basket) {
    return basket.stream().mapToInt(Integer::intValue).sum();
  }

  @Tag("failing")
  // snippet: require-full-baskets
  @Test
  void fullBasketsComeUp() {
    forAll(lists(integers().atLeast(1).atMost(99)))
        .check(
            basket -> {
              require(20, basket.size() >= 20, "twenty items or more");
              assert total(basket) >= basket.size();
            });
  }

  // end snippet

  // snippet: require-eighteen
  @Test
  void basketsOfEighteenComeUp() {
    forAll(lists(integers().atLeast(1).atMost(99)))
        .check(
            basket -> {
              require(10, basket.size() >= 18, "eighteen items or more");
              assert total(basket) >= basket.size();
            });
  }

  // end snippet

  // snippet: require-longer-baskets
  @Test
  void fullBasketsComeUpWhenBasketsAreLonger() {
    forAll(lists(integers().atLeast(1).atMost(99)).averageSize(20))
        .check(
            basket -> {
              require(10, basket.size() >= 20, "twenty items or more");
              assert total(basket) >= basket.size();
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: half-the-baskets
  @Test
  void halfTheLongerBasketsHoldTwenty() {
    forAll(lists(integers().atLeast(1).atMost(99)).averageSize(20))
        .check(
            basket -> {
              require(50, basket.size() >= 20, "twenty items or more");
            });
  }

  // end snippet

  // snippet: require-an-example
  @Test
  void aFullBasketIsCheckedEveryRun() {
    forAll(lists(integers().atLeast(1).atMost(99)))
        .example(Collections.nCopies(20, 99))
        .check(basket -> assertTrue(total(basket) >= basket.size()));
  }
  // end snippet
}
