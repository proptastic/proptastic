package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class ChoicesTest {
  @Test
  void replayClampsToEachRangeThenGivesZeros() {
    var source = Choices.replay(TypedChoices.untyped(7, 300));
    assertEquals(7, source.choice(10));
    assertEquals(255, source.choice(255));
    assertEquals(0, source.choice(1000));
    assertEquals(TypedChoices.parse("7/10 255/255 0/1000"), source.drawn());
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

  @Test
  void anEmptyBufferIsAnOverrunForAFlagToo() {
    var source = Choices.bytes(ByteBuffer.wrap(new byte[0]));
    assertThrows(Choices.Overrun.class, () -> source.flag(0.5));
  }

  @Test
  void eachDrawIsKeptWithItsBoundFlagsToo() {
    var source = Choices.random(new SplittableRandom(2));
    source.flag(0.5);
    source.choice(9);
    assertArrayEquals(new long[] {1, 9}, source.drawn().bounds());
  }

  @Test
  void typedChoicesReadAsTheyWrite() {
    var typed = TypedChoices.parse("1/1 124/255 0/1");
    assertEquals("1/1 124/255 0/1", typed.text());
    assertEquals(typed, TypedChoices.parse(typed.toString()));
    assertEquals(typed.hashCode(), TypedChoices.parse(typed.text()).hashCode());
    // a choice written without its bound fits any
    assertEquals(-1L, TypedChoices.parse("7").bound(0));
    assertEquals(TypedChoices.untyped(7), TypedChoices.parse("7"));
    assertNotEquals(TypedChoices.parse("7/9"), TypedChoices.parse("7/8"));
    assertNotEquals(TypedChoices.parse("7/9"), "7/9");
    assertEquals(0, TypedChoices.parse("").size());
    assertThrows(IllegalArgumentException.class, () -> TypedChoices.parse(" "));
    assertThrows(IllegalArgumentException.class, () -> TypedChoices.of(new long[1], new long[2]));
  }

  @Test
  void onlyARandomDrawLeansToTheLikelyValues() {
    long[] likely = {7, 1_000};
    var random = Choices.random(new SplittableRandom(4));
    int sevens = 0;
    for (int i = 0; i < 1_000; i++) {
      long value = random.choice(9, likely, 0.5);
      assertTrue(value <= 9);
      sevens += value == 7 ? 1 : 0;
    }
    // half lean, and of those half pick 7 (1,000 is past the bound): about a quarter
    assertTrue(sevens > 200, sevens + " sevens");
    // a replay reads the choice as any other
    var replay = Choices.replay(TypedChoices.untyped(3));
    assertEquals(3, replay.choice(9, likely, 1.0));
    assertEquals(TypedChoices.parse("3/9"), replay.drawn());
  }

  @Test
  void aWriteMakesTheNextDrawsItsValuesAndRecordsThem() {
    var source = Choices.random(new SplittableRandom(4));
    source.write(2, 3, 1, 0);
    assertEquals(2, source.choice(3));
    assertEquals(3, source.choice(3), "its bound itself");
    assertTrue(source.flag(0.0), "a flag written 1 at any chance");
    assertEquals(0, source.choice(9));
    assertEquals(TypedChoices.parse("2/3 3/3 1/1 0/9"), source.drawn());
  }

  @Test
  void aWriteDoesNothingInAReplay() {
    var source = Choices.replay(TypedChoices.untyped(2));
    source.write(7);
    assertEquals(2, source.choice(9));
    assertEquals(-1, source.lean(1.0, 5), "and a replay never leans");
  }

  @Test
  void aLeanPicksAtItsChanceAndNeverWhileAWriteIsPending() {
    var source = Choices.random(new SplittableRandom(5));
    var seen = new boolean[5];
    for (int i = 0; i < 1_000; i++) {
      int pick = source.lean(1.0, 5);
      assertTrue(pick >= 0 && pick < 5, "pick " + pick);
      seen[pick] = true;
      assertEquals(-1, source.lean(0.0, 5));
    }
    assertArrayEquals(new boolean[] {true, true, true, true, true}, seen);
    assertEquals(-1, source.lean(1.0, 0), "nothing to pick");
    source.write(1);
    assertEquals(-1, source.lean(1.0, 5), "a write still to be drawn");
    assertEquals(1, source.choice(9));
    assertTrue(source.lean(1.0, 5) >= 0, "and once it's drawn, leans again");
    assertEquals(0, source.drawn().values().length - 1, "a lean records nothing");
  }

  @Test
  void aWriteMakesALeaningChoiceAndAWideOneToo() {
    var source = Choices.random(new SplittableRandom(6));
    source.write(5);
    assertEquals(5, source.choice(9, new long[] {9}, 1.0));
    var max = java.math.BigInteger.TWO.pow(70);
    var index = java.math.BigInteger.TWO.pow(66).add(java.math.BigInteger.valueOf(3));
    source.writeWide(index, max);
    assertEquals(index, source.wide(max));
    assertTrue(source.lean(1.0, 3) >= 0, "nothing pending once drawn");
  }

  /**
   * A wide index drawn limb by limb is held under the max's limb only while every limb before it
   * was the max's: once one is smaller, the rest may be anything.
   */
  @Test
  void aWideIndexUnderTheMaxInAnEarlierLimbTakesAnyLaterOne() {
    var max = java.math.BigInteger.TWO.pow(64).add(java.math.BigInteger.valueOf(5));
    assertEquals(
        java.math.BigInteger.valueOf(100), Choices.replay(TypedChoices.untyped(0, 100)).wide(max));
    assertEquals(max, Choices.replay(TypedChoices.untyped(1, 100)).wide(max));
  }
}
