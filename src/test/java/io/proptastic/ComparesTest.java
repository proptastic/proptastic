package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Characters;
import io.proptastic.core.TypedChoices;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/** Comparisons kept for fuzz, and the values a search tries from them (decision 71). */
class ComparesTest {
  @Test
  void eachDoesWhatTheCodesOwnComparisonDidAndKeepsBothSidesOnlyWhileASearchRuns() {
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
}
