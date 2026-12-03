package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import org.junit.jupiter.api.Test;

/** After shrinking, a failure names the draws that fail whatever their value (decision 48). */
class ExplainTest {
  private static String failure(Runnable property) {
    return assertThrows(PropertyFailure.class, property::run).getMessage();
  }

  @Test
  void aDrawThatPlaysNoPartIsNamed() {
    var said =
        failure(
            () ->
                forAll(integers().atLeast(0).atMost(1_000), strings())
                    .seed(0x5eedL)
                    .check((cents, note) -> assertTrue(cents < 100)));
    assertThat(said).contains("fails for any: note\n").contains("cents = 100");
  }

  @Test
  void drawsThatEachMatterAreNotNamed() {
    var said =
        failure(
            () ->
                forAll(integers().atLeast(0).atMost(9), integers().atLeast(0).atMost(9))
                    .seed(0x5eedL)
                    .check((first, second) -> assertTrue(!first.equals(second))));
    assertThat(said).doesNotContain("fails for any");
  }

  /**
   * A divisor of 0 fails another way, so the divisor drawn afresh doesn't always fail as the shrunk
   * input did: it mattered. Any number of cents fails the same way.
   */
  @Test
  void anotherKindOfFailureMeansTheDrawMattered() {
    var said =
        failure(
            () ->
                forAll(integers().atLeast(0).atMost(1_000), integers().atLeast(0).atMost(9))
                    .seed(0x5eedL)
                    .check(
                        (cents, divisor) -> {
                          if (divisor == 0) {
                            throw new IllegalStateException("no divisor");
                          }
                          assertTrue(cents < 0);
                        }));
    assertThat(said).contains("fails for any: cents\n");
  }
}
