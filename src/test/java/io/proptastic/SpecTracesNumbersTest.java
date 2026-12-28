package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The numbers TLC, whose integers are 32 bits, can't be given. */
class SpecTracesNumbersTest {
  @Test
  void aNumberPast32BitsIsFoundInsideAList() {
    assertThat(SpecTraces.beyond(List.of(1L, 1L << 31))).isTrue();
    assertThat(SpecTraces.beyond(List.of(1L, (1L << 31) - 1))).isFalse();
  }
}
