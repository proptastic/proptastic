package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Numbers made their ranks (decision 203). */
class RenumberTest {
  private static List<String> renumbered(String choices) {
    return Renumber.renumbered(TypedChoices.parse(choices)).stream()
        .map(TypedChoices::text)
        .toList();
  }

  @Test
  void oddAndEvenAreRankedApartThenTogether() {
    // 3 and -2, then 50 and -50: each keeps its sign, and its place among those of its sign
    assertThat(renumbered("5/255 4/255 99/255 100/255"))
        .containsExactly("1/255 2/255 3/255 4/255", "2/255 1/255 3/255 4/255");
    assertThat(renumbered("9/255 7/255 200/255"))
        .containsExactly("3/255 1/255 2/255", "2/255 1/255 3/255");
  }

  @Test
  void equalNumbersStayEqualAnd0Stays0() {
    assertThat(renumbered("8/255 0/255 8/255 0/255 6/255"))
        .containsExactly("4/255 0/255 4/255 0/255 2/255", "2/255 0/255 2/255 0/255 1/255");
  }

  @Test
  void eachBoundIsRankedAloneAndFlagsAreLeft() {
    assertThat(renumbered("1/1 9/255 1/1 9/99 7/99"))
        .containsExactly("1/1 1/255 1/1 3/99 1/99", "1/1 1/255 1/1 2/99 1/99");
  }

  @Test
  void numbersAreRankedAsUnsigned() {
    var most = "18446744073709551615/18446744073709551615";
    assertThat(renumbered(most + " 5/18446744073709551615").get(0))
        .isEqualTo("3/18446744073709551615 1/18446744073709551615");
  }

  @Test
  void ranksThatChangeNothingAreLeftOut() {
    assertThat(renumbered("1/255 3/255 2/255")).isEmpty();
    assertThat(renumbered("1/255 3/255")).containsExactly("1/255 2/255");
    assertThat(renumbered("0/255 1/1")).isEmpty();
  }
}
