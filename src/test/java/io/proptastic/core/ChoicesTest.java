package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class ChoicesTest {
  @Test
  void replayClampsToEachRangeThenGivesZeros() {
    var source = Choices.replay(new long[] {7, 300});
    assertEquals(7, source.choice(10));
    assertEquals(255, source.choice(255));
    assertEquals(0, source.choice(1000));
    assertArrayEquals(new long[] {7, 255, 0}, source.drawn());
    assertArrayEquals(new long[] {10, 255, 1000}, source.bounds());
  }

  @Test
  void randomStaysInRangeUnsignedToo() {
    var source = Choices.random(new SplittableRandom(1));
    for (int i = 0; i < 10_000; i++) {
      assertTrue(source.choice(5) <= 5);
      long wide = source.choice(-2L);
      assertTrue(Long.compareUnsigned(wide, -2L) <= 0);
    }
  }

  @Test
  void aByteBufferMakesChoicesWithinTheirRanges() {
    var source = Choices.bytes(ByteBuffer.wrap(new byte[] {0, 42, 1, 2}));
    assertTrue(source.flag(0.875));
    assertEquals(42, source.choice(255));
    assertEquals(0x0102 % 1001, source.choice(1000));
  }

  @Test
  void aShortBufferIsAnOverrunNotAnError() {
    var source = Choices.bytes(ByteBuffer.wrap(new byte[] {0}));
    assertThrows(Choices.Overrun.class, () -> source.choice(1000));
  }
}
