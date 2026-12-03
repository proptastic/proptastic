package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** floats(), and the float edges both float domains draw (decision 88). */
class FloatsTest {
  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  private static <T> List<T> drawn(Domain<T> domain) {
    var drawn = new ArrayList<T>();
    forAll(domain).tries(5_000).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  @Test
  void floatsReachTheirOwnEndsAndEdges() {
    var floats = drawn(floats());
    assertThat(floats).contains(Float.MAX_VALUE, -Float.MAX_VALUE, Float.MIN_VALUE, -0.0f);
    assertThat(floats).anyMatch(number -> number.isNaN());
    assertThat(floats).anyMatch(number -> number.isInfinite());
  }

  @Test
  void doublesDrawNegativeZeroAndTheSmallestSubnormalToo() {
    assertThat(drawn(doubles())).contains(-0.0, Double.MIN_VALUE);
  }

  @Test
  void finiteAndBoundedFloatsHaveNoEdgesButTheirEnds() {
    assertThat(drawn(floats().finite())).noneMatch(number -> number.isNaN() || number.isInfinite());
    var unit = drawn(floats().atLeast(0).lessThan(1));
    assertThat(unit).allMatch(number -> number >= 0 && number < 1);
    assertThat(unit).contains(Math.nextDown(1f));
  }

  @Test
  void aFailureShrinksToZero() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(floats())
                    .check(
                        number -> {
                          throw new AssertionError("no");
                        }));
    assertThat(failure.getMessage()).contains("number = 0.0", ".example(0.0f)");
  }

  @Test
  void anEmptyRangeIsRefused() {
    assertThatThrownBy(() -> floats().atLeast(2).atMost(1)).hasMessageContaining("has no values");
  }
}
