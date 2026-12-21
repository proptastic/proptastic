package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A replay with holes (decision 192): each hole's span drawn afresh, at random or as its simplest
 * value, and the replay going on after it, however many choices the hole drew.
 */
class HolesTest {
  /** The choices of `[5, 6, 7]` from [#BYTES], each with its bound. */
  private static TypedChoices fiveSixSeven() {
    var number = integers().atLeast(0).atMost(255);
    var untyped =
        TypedChoices.untyped(
            1,
            number.plainChoices(5)[0],
            1,
            number.plainChoices(6)[0],
            1,
            number.plainChoices(7)[0],
            0);
    var replay = Choices.replay(untyped);
    assertThat(new Source(replay).draw(BYTES)).isEqualTo(List.of(5, 6, 7));
    return replay.drawn();
  }

  private static final ListDomain<Integer> BYTES = lists(integers().atLeast(0).atMost(255));

  /** The spans `choices` draw, as a property's draw of [#BYTES]. */
  private static Spans spans(TypedChoices choices) {
    var replay = Choices.spanned(choices);
    new Source(replay).draw(Spans.Label.DRAW, BYTES);
    return replay.drawn().spans();
  }

  /** The element at `place` of the list `choices` draw, as a hole. */
  private static Choices.Hole element(TypedChoices choices, int place, Long seed) {
    var spans = spans(choices);
    int seen = 0;
    for (int span = 0; span < spans.size(); span++) {
      if (spans.label(span) == Spans.Label.ELEMENT && seen++ == place) {
        return new Choices.Hole(
            spans.from(span), spans.to(span), spans.label(span), spans.depth(span), seed);
      }
    }
    throw new AssertionError("no element " + place);
  }

  @Test
  void aHoleWithNoSeedDrawsItsSimplestValue() {
    var choices = fiveSixSeven();
    var holed = Choices.holed(choices, List.of(element(choices, 1, null)));
    assertThat(new Source(holed).draw(Spans.Label.DRAW, BYTES)).isEqualTo(List.of(5, 0, 7));
  }

  @Test
  void aSeededHoleDrawsAfreshAndTheReplayGoesOn() {
    var choices = fiveSixSeven();
    boolean other = false;
    for (long seed = 0; seed < 20; seed++) {
      var holed = Choices.holed(choices, List.of(element(choices, 1, seed)));
      var drawn = new Source(holed).draw(Spans.Label.DRAW, BYTES);
      assertThat(drawn).hasSize(3);
      assertThat(drawn.get(0)).isEqualTo(5);
      assertThat(drawn.get(2)).isEqualTo(7);
      other |= drawn.get(1) != 6;
    }
    assertThat(other).isTrue();
  }

  @Test
  void severalHolesAreEachDrawnAfresh() {
    var choices = fiveSixSeven();
    var holes = List.of(element(choices, 0, null), element(choices, 2, null));
    var holed = Choices.holed(choices, holes);
    assertThat(new Source(holed).draw(Spans.Label.DRAW, BYTES)).isEqualTo(List.of(0, 6, 0));
  }

  /** A hole whose place, label or depth isn't a span's is drawn as replayed. */
  @Test
  void aHoleThatMatchesNoSpanChangesNothing() {
    var choices = fiveSixSeven();
    var hole = element(choices, 1, null);
    for (var other :
        List.of(
            new Choices.Hole(hole.from() + 1, hole.to(), hole.label(), hole.depth(), null),
            new Choices.Hole(hole.from(), hole.to(), Spans.Label.FIELD, hole.depth(), null),
            new Choices.Hole(hole.from(), hole.to(), hole.label(), hole.depth() + 1, null))) {
      var holed = Choices.holed(choices, List.of(other));
      assertThat(new Source(holed).draw(Spans.Label.DRAW, BYTES)).isEqualTo(List.of(5, 6, 7));
    }
  }

  /** A whole draw as a hole: the draws after it replay as before. */
  @Test
  void aDrawAsAHoleKeepsTheDrawsAfterIt() {
    var choices = TypedChoices.of(new long[] {40, 50}, new long[] {0xFFFF_FFFFL, 0xFFFF_FFFFL});
    var replay = Choices.spanned(choices);
    var source = new Source(replay);
    source.draw(Spans.Label.DRAW, integers());
    int second = source.draw(Spans.Label.DRAW, integers());
    var spans = replay.drawn().spans();
    var hole = new Choices.Hole(spans.from(0), spans.to(0), Spans.Label.DRAW, 0, 3L);
    var holed = new Source(Choices.holed(choices, List.of(hole)));
    holed.draw(Spans.Label.DRAW, integers());
    assertThat(holed.draw(Spans.Label.DRAW, integers())).isEqualTo(second);
  }
}
