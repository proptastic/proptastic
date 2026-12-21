package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.Relations.Relation;
import io.proptastic.core.Choices;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The pieces of decision 193's relations and decision 192's parts: which relation two values hold,
 * how it's said, how a choice is nudged, and which spans are parts.
 */
class RelationsTest {
  @Test
  void aRelationIsFoundBetweenTwoValues() {
    assertThat(Relation.between("7", "7", true)).isEqualTo(Relation.SAME);
    assertThat(Relation.between("\"a\"", "\"a\"", false)).isEqualTo(Relation.SAME);
    assertThat(Relation.between("7", "8", true)).isEqualTo(Relation.NEXT);
    assertThat(Relation.between("7", "6", true)).isEqualTo(Relation.PREVIOUS);
    assertThat(Relation.between("7", "-7", true)).isEqualTo(Relation.NEGATED);
    assertThat(Relation.between("7", "9", true)).isNull();
    // only whole numbers relate but by equality
    assertThat(Relation.between("7", "8", false)).isNull();
    // 2147483647 + 1 isn't -2147483648: they're compared as numbers, not as ints wrap
    assertThat(Relation.between("2147483647", "-2147483648", true)).isNull();
  }

  @Test
  void aRelationIsAppliedAsNumbers() {
    assertThat(Relation.SAME.applied("x")).isEqualTo("x");
    assertThat(Relation.NEXT.applied("9223372036854775807")).isEqualTo("9223372036854775808");
    assertThat(Relation.PREVIOUS.applied("0")).isEqualTo("-1");
    assertThat(Relation.NEGATED.applied("-3")).isEqualTo("3");
    // -0 is 0, which equality says
    assertThat(Relation.NEGATED.applied("0")).isNull();
    assertThat(Relation.NEXT.applied("\"a\"")).isNull();
  }

  @Test
  void aRelationIsSaidByTheEarlierDrawsName() {
    assertThat(Relation.SAME.said("a")).isEqualTo("a");
    assertThat(Relation.NEXT.said("a")).isEqualTo("a + 1");
    assertThat(Relation.PREVIOUS.said("a")).isEqualTo("a - 1");
    assertThat(Relation.NEGATED.said("a")).isEqualTo("-a");
  }

  @Test
  void valuesAreOfOneKindAsJavaNamesThem() {
    assertThat(Relations.kind(1)).isEqualTo(Relations.kind(2)).isNotEqualTo(Relations.kind(1L));
    assertThat(Relations.kind(List.of(1))).isEqualTo(Relations.kind(new ArrayList<>()));
    assertThat(Relations.kind(Set.of())).isNotEqualTo(Relations.kind(List.of()));
    assertThat(Relations.kind(java.util.Map.of())).isNotEqualTo(Relations.kind(Set.of()));
    assertThat(Relations.kind(new java.util.ArrayDeque<>())).isEqualTo("java.util.Collection");
    assertThat(Relations.kind(null)).isNull();
    assertThat(Relations.whole(1)).isTrue();
    assertThat(Relations.whole(1L)).isTrue();
    assertThat(Relations.whole((short) 1)).isTrue();
    assertThat(Relations.whole((byte) 1)).isTrue();
    assertThat(Relations.whole(BigInteger.ONE)).isTrue();
    assertThat(Relations.whole(1.0)).isFalse();
    assertThat(Relations.whole("1")).isFalse();
  }

  @Test
  void aChoiceIsNudgedWithinItsBound() {
    var choices = TypedChoices.of(new long[] {9, 3}, new long[] {9, 4});
    assertThat(Relations.nudged(choices, 1).values()).containsExactly(9, 4);
    assertThat(Relations.nudged(choices, -3).values()).containsExactly(9, 0);
    assertThat(Relations.nudged(choices, 0).values()).containsExactly(9, 3);
    assertThat(Relations.nudged(choices, 2)).isNull();
    assertThat(Relations.nudged(choices, -4)).isNull();
    assertThat(Relations.nudged(TypedChoices.empty(), 1)).isNull();
    var most = TypedChoices.of(new long[] {-1L}, new long[] {-1L});
    assertThat(Relations.nudged(most, 1)).isNull();
    assertThat(Relations.nudged(most, -1).values()).containsExactly(-2L);
  }

  /** The spans `choices` draw from `domain`, as a property's one draw. */
  private static Spans spans(Domain<?> domain, TypedChoices choices) {
    var replay = Choices.spanned(choices);
    new Source(replay).draw(Spans.Label.DRAW, domain);
    return replay.drawn().spans();
  }

  record Pair(int left, List<Integer> right) {}

  @Test
  void aPartIsARecordsFieldOrAListsElementOutermostFirst() {
    var domain = domain(integers(), lists(integers()), Pair::new);
    var spans = spans(domain, TypedChoices.untyped(4, 1, 5, 1, 6, 0));
    var labels = Parts.candidates(spans).stream().map(spans::label).toList();
    assertThat(labels)
        .containsExactly(
            Spans.Label.FIELD, Spans.Label.FIELD, Spans.Label.ELEMENT, Spans.Label.ELEMENT);
    var sets = spans(sets(integers()), TypedChoices.untyped(1, 5, 1, 6, 0));
    assertThat(Parts.candidates(sets)).isEmpty();
    var strings = spans(strings(), TypedChoices.untyped(1, 5, 1, 6, 0));
    assertThat(Parts.candidates(strings)).isEmpty();
  }

  @Test
  void atMostSixteenPartsAreChecked() {
    var many = new long[41];
    for (int at = 0; at < 40; at += 2) {
      many[at] = 1;
    }
    var spans = spans(lists(integers()), TypedChoices.untyped(many));
    assertThat(Parts.candidates(spans)).hasSize(Parts.MOST);
    assertThat(Parts.candidates(spans).get(0)).isEqualTo(1);
  }

  @Test
  void anEmptyPartIsNone() {
    var spans = spans(lists(integers().atLeast(0).atMost(0)).ofSize(2), TypedChoices.empty());
    assertThat(Parts.candidates(spans)).isEmpty();
  }

  @Test
  void theDrawsAreTheSpansAtTheTop() {
    var replay = Choices.spanned(TypedChoices.untyped(1, 5, 0, 7));
    var source = new Source(replay);
    source.draw(Spans.Label.DRAW, lists(integers()));
    source.draw(Spans.Label.DRAW, integers());
    var draws = Relations.draws(replay.drawn().spans());
    assertThat(draws).containsExactly(new Relations.Field(0, 3), new Relations.Field(3, 4));
  }
}
