package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.proptastic.core.Characters;
import io.proptastic.core.TypedChoices;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Comparisons kept for fuzz, and the values a search tries from them (decision 71). */
class ComparesTest {
  @Test
  void
      eachDoesWhatTheCodesOwnComparisonDidAndKeepsBothSidesOfTwoComputedValuesOnlyWhileASearchRuns() {
    assertThat(Compares.icmp(1, 2)).isNegative();
    assertThat(Compares.lcmp(5L, 5L)).isZero();
    assertThat(Compares.equals("a", "a")).isTrue();
    assertThat(Compares.numbers()).isEmpty();
    Compares.keep(true);
    Compares.icmp(3, 70);
    Compares.lcmp(9L, 1_000L);
    Compares.equals("abc", "proptastic");
    Compares.equals("same", "same");
    assertThat(Compares.numbers()).containsExactly(3, 70, 9, 1_000);
    assertThat(Compares.texts()).containsExactly("proptastic");
    Compares.keep(false);
    assertThat(Compares.numbers()).isEmpty();
  }

  @Test
  void aComparisonWithAConstantKeepsTheConstantAloneAndAnEqualOneNothing() {
    Compares.keep(true);
    assertThat(Compares.icmpConstant(7, 0xCA)).isNegative();
    assertThat(Compares.lcmpConstant(9L, 1_000L)).isNegative();
    assertThat(Compares.icmpConstant(6, 6)).isZero();
    Compares.icmp(4, 4);
    assertThat(Compares.numbers()).containsExactly(0xCA, 1_000);
    Compares.keep(false);
  }

  @Test
  void aComparisonWithAConstantKeepsNothingOutsideASearchAndNothingWhenEqual() {
    Compares.keep(false);
    assertThat(Compares.icmpConstant(7, 0xCA)).isNegative();
    assertThat(Compares.lcmpConstant(1_001L, 1_000L)).isPositive();
    assertThat(Compares.numbers()).isEmpty();
    Compares.keep(true);
    assertThat(Compares.lcmpConstant(5L, 5L)).isZero();
    assertThat(Compares.numbers()).isEmpty();
    Compares.keep(false);
  }

  @Test
  void anInputKeepsItsFirst64Comparisons() {
    Compares.keep(true);
    for (int each = 0; each < Compares.TABLE; each++) {
      Compares.icmpConstant(-1, each);
    }
    Compares.icmpConstant(-1, 1_000);
    Compares.icmp(-1, 2_000);
    for (int each = 0; each < Compares.TABLE + 1; each++) {
      Compares.equals("", "s" + each);
    }
    assertThat(Compares.numbers()).hasSize(Compares.TABLE).doesNotContain(1_000L, 2_000L);
    assertThat(Compares.numbers()[0]).isZero();
    assertThat(Compares.texts()).hasSize(Compares.TABLE).startsWith("s0").doesNotContain("s64");
    Compares.keep(false);
  }

  /** Code under test that compares on several threads never fails for being searched. */
  @Test
  void comparisonsOnSeveralThreadsNeverThrow() {
    var inputs = new AtomicInteger(200_000);
    Compares.keep(true);
    assertThatCode(() ->
            IntStream.range(0, 4)
                .parallel()
                .forEach(thread -> compareUntilNoneIsLeft(inputs, thread == 0)))
        .doesNotThrowAnyException();
    assertThat(Compares.numbers()).hasSizeLessThanOrEqualTo(Compares.TABLE * 2);
    assertThat(Compares.texts()).hasSizeLessThanOrEqualTo(Compares.TABLE);
    Compares.keep(false);
  }

  /** Compares for each of {@code inputs}, starting the tables again for one where told to. */
  private static void compareUntilNoneIsLeft(AtomicInteger inputs, boolean starts) {
    while (inputs.getAndDecrement() > 0) {
      if (starts) {
        Compares.keep(true);
      }
      for (int each = 0; each < Compares.TABLE; each++) {
        Compares.icmp(-1, each);
        Compares.equals("", "other");
      }
    }
  }

  @Test
  void aComparedNumberGoesIntoAChoiceItFitsAndTheMostComparedComeFirst() {
    var dictionary = new Dictionary();
    for (int each = 0; each < 100; each++) {
      dictionary.add(new long[] {70}, new String[0]);
    }
    dictionary.add(new long[] {999}, new String[0]);
    var from = TypedChoices.of(new long[] {1, 2}, new long[] {255, 1});
    var random = new SplittableRandom(1);
    boolean seventy = false;
    for (int each = 0; each < 200; each++) {
      var into = dictionary.into(random, from).values();
      assertThat(into[1]).isEqualTo(2);
      seventy |= into[0] == 70;
    }
    assertThat(seventy).isTrue();
  }

  @Test
  void aComparedStringIsWrittenWhereAStringsCharactersStart() {
    var dictionary = new Dictionary();
    dictionary.add(new long[0], new String[] {"ab"});
    var from = TypedChoices.of(new long[] {1, 5, 0}, new long[] {1, Characters.BOUND, 1});
    var into = dictionary.into(new SplittableRandom(2), from).values();
    assertThat(into).startsWith(1, StringDomain.choiceOf('a'), 1, StringDomain.choiceOf('b'), 0);
    assertThat(new Dictionary().into(new SplittableRandom(2), from)).isEqualTo(from);
  }

  @Test
  void twoComputedValuesThatDifferAreKeptOnlyWhileASearchRuns() {
    Compares.keep(false);
    assertThat(Compares.icmp(3, 70)).isNegative();
    assertThat(Compares.lcmp(9L, 1_000L)).isNegative();
    assertThat(Compares.numbers()).isEmpty();
  }

  @Test
  void aStringIsKeptOnlyWhileASearchRunsAndOnlyWhenComparedWithAnotherString() {
    Compares.keep(false);
    assertThat(Compares.equals("abc", "proptastic")).isFalse();
    assertThat(Compares.texts()).isEmpty();
    Compares.keep(true);
    assertThat(Compares.equals("5", 5)).isFalse();
    assertThat(Compares.equals("abc", null)).isFalse();
    assertThat(Compares.equals("same", "same")).isTrue();
    assertThat(Compares.texts()).isEmpty();
    Compares.keep(false);
  }

  @Test
  void anInputKeepsBothSidesOfItsFirst64ComparisonsOfComputedValues() {
    Compares.keep(true);
    for (int each = 0; each <= Compares.TABLE; each++) {
      Compares.icmp(-1, each);
    }
    assertThat(Compares.numbers()).hasSize(2 * Compares.TABLE).endsWith(-1, Compares.TABLE - 1);
    Compares.keep(false);
  }
}
