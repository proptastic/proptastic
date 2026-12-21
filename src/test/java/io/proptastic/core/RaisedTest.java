package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** A draw's choices raised at one place, as bringing two draws together raises them. */
class RaisedTest {
  private static TypedChoices one(long value, long bound) {
    return TypedChoices.of(new long[] {value}, new long[] {bound});
  }

  @Test
  void aChoiceIsRaisedUpToItsBound() {
    assertThat(Relate.raised(one(5, 10), 0, 2).values()).containsExactly(7);
    assertThat(Relate.raised(one(8, 10), 0, 2).values()).containsExactly(10);
    assertThat(Relate.raised(one(9, 10), 0, 2)).isNull();
  }

  /** A choice of 2^64-1 raised wraps to 0, which isn't above it. */
  @Test
  void notPastTheLastChoice() {
    assertThat(Relate.raised(one(-1L, -1L), 0, 1)).isNull();
    assertThat(Relate.raised(one(-2L, -1L), 0, 1).values()).containsExactly(-1L);
  }
}
