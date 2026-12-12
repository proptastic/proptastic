package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

/** One label's climb: what it tries next, from what the tries before it scored (decision 177). */
class ClimbTest {
  /** What a climb tries from {@code start}, each try scored by {@code score}. */
  private static List<String> tries(
      long seed, int count, TypedChoices start, ToDoubleFunction<TypedChoices> score) {
    var random = new SplittableRandom(seed);
    var climb = new Climb();
    climb.scored(score.applyAsDouble(start), start);
    var ran = new ArrayList<String>();
    for (int run = 0; run < count; run++) {
      var next = climb.next(random);
      ran.add(next.text());
      climb.scored(score.applyAsDouble(next), next);
    }
    return ran;
  }

  private static double total(TypedChoices choices) {
    double total = 0;
    for (int at = 0; at < choices.size(); at++) {
      total += choices.value(at);
    }
    return total;
  }

  /** Minus how far the one number is from 700; none at all is the farthest. */
  private static double near700(TypedChoices choices) {
    return choices.size() == 0 ? -1_000 : -Math.abs(choices.value(0) - 700);
  }

  private static TypedChoices one(long value, long bound) {
    return TypedChoices.of(new long[] {value}, new long[] {bound});
  }

  /**
   * Up one from 660 scores higher, so the next goes up one again, then 2, 4, 8, 16 and 32, past
   * 700; then back half as far each time, to 700.
   */
  @Test
  void aChangeThatHelpedGoesTwiceAsFarThenHalf() {
    assertThat(tries(3, 13, one(40, 1_000), ClimbTest::near700))
        .containsExactly(
            "",
            "40/1000",
            "660/1000",
            "1000/1000",
            "661/1000",
            "662/1000",
            "664/1000",
            "668/1000",
            "676/1000",
            "692/1000",
            "724/1000",
            "708/1000",
            "700/1000");
  }

  /** Down as well as up: from 345, down one to 344 helps, so 342, 338, toward 300. */
  @Test
  void aChangeThatHelpedGoesFurtherDownToo() {
    assertThat(
            tries(
                1,
                10,
                one(900, 1_000),
                choices -> choices.size() == 0 ? -1e9 : -Math.abs(choices.value(0) - 300)))
        .containsExactly(
            "346/1000",
            "402/1000",
            "",
            "177/1000",
            "",
            "173/1000",
            "345/1000",
            "344/1000",
            "342/1000",
            "338/1000");
  }

  /** From 814, twice as far is past the choice's most, 1,000, so the climb goes another way. */
  @Test
  void aChangeStopsAtTheMostItsChoiceCanBe() {
    assertThat(tries(0, 10, one(600, 1_000), ClimbTest::first))
        .containsExactly(
            "606/1000",
            "0/1000",
            "619/1000",
            "632/1000",
            "658/1000",
            "710/1000",
            "814/1000",
            "",
            "1000/1000",
            "");
  }

  /** The same climb where the most is 1,671: from 839, twice as far lands on it, and it's taken. */
  @Test
  void aChangeMayReachTheMostItsChoiceCanBe() {
    assertThat(tries(0, 11, one(1, 1_671), ClimbTest::first))
        .containsExactly(
            "7/1671",
            "0/1671",
            "20/1671",
            "33/1671",
            "59/1671",
            "111/1671",
            "215/1671",
            "423/1671",
            "839/1671",
            "1671/1671",
            "");
  }

  /**
   * A move of more than a quarter of every bit isn't doubled, as twice it wouldn't fit; and once
   * the same move again would wrap past the most a choice can be, round to a small one, it stops.
   */
  @Test
  void aBigChangeIsNeitherDoubledNorWrapped() {
    assertThat(tries(5, 6, one(1, -1), ClimbTest::unsigned))
        .map(text -> text.replace("/18446744073709551615", ""))
        .containsExactly(
            "1",
            "1",
            "8350974385709173517",
            "16701948771418347033",
            "16701948771418347032",
            "13145571946871622659");
  }

  /**
   * A best another label's try made may be shorter than where the last change that helped was: that
   * change isn't made again, and the climb goes on from the new best.
   */
  @Test
  void aShorterBestEndsTheChangeThatHelped() {
    var climb = new Climb();
    climb.scored(1, TypedChoices.of(new long[] {3, 4}, new long[] {9, 9}));
    var random = new SplittableRandom(2);
    var changed = climb.next(random);
    assertThat(changed.text()).isEqualTo("3/9 3/9");
    climb.scored(2, changed);
    climb.scored(3, one(5, 9));
    assertThat(climb.next(random).text()).isEmpty();
  }

  private static double first(TypedChoices choices) {
    return choices.size() == 0 ? -1 : choices.value(0);
  }

  private static double unsigned(TypedChoices choices) {
    return choices.size() == 0
        ? -1
        : Long.toUnsignedString(choices.value(0)).transform(Double::parseDouble);
  }

  /** Two good tries join: the best up to a point, then another from any, so it may grow. */
  @Test
  void goodTriesJoin() {
    var start = TypedChoices.of(new long[] {3, 4}, new long[] {9, 9});
    assertThat(tries(5, 8, start, ClimbTest::total))
        .containsExactly(
            "3/9 4/9 3/9 4/9",
            "3/9 4/9",
            "3/9 4/9 3/9 4/9",
            "3/9 4/9 1/9 4/9",
            "",
            "4/9 4/9 3/9 4/9",
            "5/9 4/9 3/9 4/9",
            "7/9 4/9 3/9 4/9");
  }

  /**
   * A score that grows with the length joins from then on; one that only a change can raise
   * changes: whichever has paid is taken more.
   */
  @Test
  void theWayThatPaysIsTakenMore() {
    var start = TypedChoices.of(new long[] {3, 4}, new long[] {9, 9});
    var longest = tries(1, 60, start, choices -> choices.size());
    assertThat(longest.get(59).split(" ").length).isGreaterThan(40);
    // one number: a join is the number again, or nothing
    var nearest = tries(2, 200, one(40, 1_000), ClimbTest::near700);
    assertThat(nearest.subList(100, 200).stream().filter(""::equals).count()).isLessThan(25);
  }

  /** As a discarded one says none, so no change is made again. */
  @Test
  void aTryWithNoScoreDidntHelp() {
    var climb = new Climb();
    climb.scored(1, one(40, 1_000));
    var random = new SplittableRandom(3);
    var ran = new ArrayList<String>();
    for (int run = 0; run < 12; run++) {
      ran.add(climb.next(random).text());
    }
    assertThat(ran)
        .containsExactly(
            "",
            "40/1000",
            "660/1000",
            "1000/1000",
            "41/1000",
            "49/1000",
            "40/1000",
            "40/1000 40/1000",
            "1000/1000",
            "20/1000",
            "80/1000",
            "41/1000");
  }

  /** Past 9223372036854775807, the largest signed one, then back by halves. */
  @Test
  void aChoiceOfEveryBitClimbsPastTheLargestSignedOne() {
    var ran = tries(7, 13, one(9_000_000_000_000_000_000L, -1), ClimbTest::near12e18);
    assertThat(ran)
        .map(text -> text.replace("/18446744073709551615", ""))
        .containsExactly(
            "9000000000000000000",
            "0",
            "0",
            "9000000000000000000 9000000000000000000",
            "0",
            "",
            "4500000000000000000",
            "9803848125589857807",
            "10607696251179715614",
            "12215392502359431228",
            "15430785004718862456",
            "13823088753539146842",
            "13019240627949289035");
  }

  private static double near12e18(TypedChoices choices) {
    return choices.size() == 0
        ? -1e30
        : -Math.abs(
            Long.toUnsignedString(choices.value(0)).transform(Double::parseDouble) - 1.2e19);
  }

  /** Of one score the first found stays the best, so it's what a change starts from. */
  @Test
  void aTieKeepsTheFirst() {
    var climb = new Climb();
    climb.scored(5, one(0, 0));
    climb.scored(5, TypedChoices.of(new long[3], new long[3]));
    climb.scored(4, TypedChoices.of(new long[5], new long[5]));
    assertThat(climb.best()).isEqualTo(5);
    var random = new SplittableRandom(1);
    var sizes = new TreeMap<Integer, Integer>();
    for (int run = 0; run < 600; run++) {
      sizes.merge(climb.next(random).size(), 1, Integer::sum);
    }
    // half are the one choice changed; a join is at most one choice and then the five
    assertThat(sizes.get(1)).isGreaterThan(250);
    assertThat(sizes.lastKey()).isEqualTo(6);
  }

  /** Two labels' climbs, in turn, from one stream. */
  @Test
  void theLabelsTakeTurns() {
    var targeting = new Targeting(new SplittableRandom(0x5eedL ^ 0x7A26_E7ED_5EEDL));
    assertThat(targeting.started()).isFalse();
    targeting.scored(
        Map.of("a", 1.0), TypedChoices.of(new long[] {5, 0, 1_000}, new long[] {9, 9, 1_000}));
    targeting.scored(Map.of("b", 1.0), TypedChoices.of(new long[] {3, 1}, new long[] {7, 1}));
    assertThat(targeting.started()).isTrue();
    var ran = new ArrayList<String>();
    for (int run = 0; run < 6; run++) {
      ran.add(Arrays.toString(targeting.next().values()));
    }
    assertThat(ran)
        .containsExactly(
            "[5, 5, 0, 1000]", "[3, 1]", "[5, 1, 1000]", "[3, 0]", "[5, 8, 1000]", "[3, 1, 1]");
    assertThat(targeting.scores()).containsExactly(Map.entry("a", 1.0), Map.entry("b", 1.0));
  }

  @Test
  void aBestOfNoChoicesClimbsToNoChoices() {
    assertThat(tries(1, 3, TypedChoices.empty(), ClimbTest::total)).containsExactly("", "", "");
  }
}
