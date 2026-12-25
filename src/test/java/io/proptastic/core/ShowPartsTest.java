package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A value's parts as the explain phase finds and leaves them out (decision 192): where two values
 * differ, item by item, whether that item can be left out, and the value with it as {@code _}.
 */
class ShowPartsTest {
  private static final Show SHOW = Show.anywhere();

  record Order(int id, int quantity, String note) {}

  /** An order of another kind, with as many components. */
  record Refund(int id, int quantity, String note) {}

  @Test
  void aDifferenceIsFoundAtTheInnermostItemThatHoldsIt() {
    var three = List.of(0, 1, 2);
    assertThat(SHOW.differs(three, List.of(0, 1, 2))).isNull();
    assertThat(SHOW.differs(three, List.of(0, 9, 2))).containsExactly(1);
    assertThat(SHOW.differs(three, List.of(9, 9, 2))).isEmpty();
    assertThat(SHOW.differs(three, List.of(0, 1, 2, 3))).isEmpty();
    assertThat(SHOW.differs(three, 0)).isEmpty();
    assertThat(SHOW.differs(7, 7)).isNull();
    assertThat(SHOW.differs(7, 8)).isEmpty();
    var nested = List.of(new Order(1, 15, ""), new Order(2, 3, "x"));
    assertThat(SHOW.differs(nested, List.of(new Order(1, 16, ""), new Order(2, 3, "x"))))
        .containsExactly(0, 1);
    assertThat(SHOW.differs(Optional.of(1), Optional.empty())).isEmpty();
    // as many items in other brackets read as another value, not the same one
    assertThat(SHOW.differs(new Order(1, 2, ""), new Refund(1, 2, ""))).isEmpty();
  }

  @Test
  void anItemReadsAsItDoesInTheValue() {
    var nested = List.of(0, new Order(1, 15, "x"));
    assertThat(SHOW.item(nested, new int[] {0})).contains("0");
    assertThat(SHOW.item(nested, new int[] {1, 1})).contains("15");
    assertThat(SHOW.item(nested, new int[] {})).contains(SHOW.value(nested));
    assertThat(SHOW.item(nested, new int[] {2})).isEmpty();
    assertThat(SHOW.item(nested, new int[] {0, 0})).isEmpty();
  }

  @Test
  void onlyAnItemInBracketsCanBeLeftOut() {
    var nested = List.of(0, new Order(1, 15, ""));
    assertThat(SHOW.elidable(nested, new int[] {0})).isTrue();
    assertThat(SHOW.elidable(nested, new int[] {1, 1})).isTrue();
    assertThat(SHOW.elidable(nested, new int[] {})).isFalse();
    assertThat(SHOW.elidable(nested, new int[] {2})).isFalse();
    assertThat(SHOW.elidable(nested, new int[] {0, 0})).isFalse();
    // a map's entry, and what's in one, says which it is by its key
    var map = Map.of("k", List.of(1, 2));
    assertThat(SHOW.elidable(map, new int[] {0})).isFalse();
    assertThat(SHOW.elidable(map, new int[] {0, 0, 1})).isFalse();
    assertThat(SHOW.elidable(Set.of(1), new int[] {0})).isTrue();
    // a record in a list is an item, as a number is
    assertThat(SHOW.elidable(List.of(new Order(1, 2, "")), new int[] {0})).isTrue();
  }

  @Test
  void partsLeftOutReadAsAPattern() {
    var nested = List.of(0, new Order(1, 15, ""), 2);
    // the record's name as this class is named where it runs, which a copy of it renames
    var order = SHOW.value(new Order(1, 15, ""));
    var made = order.substring(0, order.indexOf('('));
    assertThat(SHOW.value(nested, List.of(), 0, 100)).isEqualTo(SHOW.value(nested));
    assertThat(
            SHOW.value(nested, List.of(new int[] {0}, new int[] {1, 0}, new int[] {1, 2}), 0, 100))
        .isEqualTo("[_, " + made + "(_, 15, _), 2]");
    assertThat(SHOW.value(nested, List.of(new int[] {2}), 0, 100))
        .isEqualTo("[0, " + order + ", _]");
    assertThat(SHOW.value(7, List.of(new int[] {0}), 0, 100)).isEqualTo("7");
    assertThat(
            SHOW.value(
                List.of(1, 2, 3), List.of(new int[] {0}, new int[] {1}, new int[] {2}), 0, 100))
        .isEqualTo("[_, _, _]");
  }

  @Test
  void aValueWithPartsLeftOutBreaksAsAnyDoes() {
    var wide = List.of("a".repeat(30), "b".repeat(30), "c".repeat(30));
    assertThat(SHOW.value(wide, List.of(new int[] {1}), 0, 40))
        .isEqualTo("[\n    \"" + "a".repeat(30) + "\",\n    _,\n    \"" + "c".repeat(30) + "\"]");
  }
}
