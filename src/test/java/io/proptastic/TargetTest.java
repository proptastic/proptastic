package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * target(score): from a quarter of the way in, the tries climb toward higher scores (decision 62).
 */
class TargetTest {
  private static long total(List<Integer> basket) {
    return basket.stream().mapToLong(Integer::longValue).sum();
  }

  /**
   * How many of 40 seeds find a basket of 25,000 or more in 400 tries, scoring each try by its
   * total or not.
   */
  private static int found(boolean aim) {
    int found = 0;
    for (long seed = 1; seed <= 40; seed++) {
      try {
        forAll(lists(integers().atLeast(0).atMost(1_000)))
            .seed(seed)
            .tries(400)
            .check(
                basket -> {
                  if (aim) {
                    target(total(basket));
                  }
                  assertThat(total(basket)).isLessThan(25_000);
                });
      } catch (PropertyFailure failure) {
        found++;
      }
    }
    return found;
  }

  /**
   * Over 40 seeds, random tries never reach a basket of 25,000; targeted ones do from 15 or more. A
   * saved failure would replay for every seed after the first that found one, so neither is kept.
   */
  @Test
  void targetedTriesFindWhatRandomOnesMiss() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Setting.CORPUS.property(), "off");
    try {
      assertThat(found(false)).isZero();
      assertThat(found(true)).isGreaterThanOrEqualTo(15);
    } finally {
      System.clearProperty(Settings.REPLAY);
      System.clearProperty(Setting.CORPUS.property());
    }
  }

  @Test
  void aScoreIsANumber() {
    assertThatThrownBy(() -> target(Double.NaN)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aTargetDoesntChangeWhatTheRandomTriesDraw() {
    var plain = new java.util.ArrayList<List<Integer>>();
    var scored = new java.util.ArrayList<List<Integer>>();
    forAll(lists(integers())).seed(9).tries(40).check(plain::add);
    forAll(lists(integers()))
        .seed(9)
        .tries(40)
        .check(
            basket -> {
              scored.add(basket);
              target(basket.size());
            });
    // the first quarter is random, as without a target; the rest climb
    assertThat(scored.subList(0, 10)).isEqualTo(plain.subList(0, 10));
  }
}
