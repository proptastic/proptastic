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

  /** The spans `choices` draw from `draws`, each a property's draw. */
  private static Spans spans(TypedChoices choices, List<Domain<?>> draws) {
    var replay = Choices.spanned(choices);
    var source = new Source(replay);
    draws.forEach(draw -> source.draw(Spans.Label.DRAW, draw));
    return replay.drawn().spans();
  }

  /** The first draw of `choices`, as a hole drawn from `seed`. */
  private static Choices.Hole first(TypedChoices choices, List<Domain<?>> draws, Long seed) {
    var spans = spans(choices, draws);
    return new Choices.Hole(spans.from(0), spans.to(0), Spans.Label.DRAW, 0, seed);
  }

  /**
   * A seeded hole draws what its seed draws at random, leaning, writing and drawing wide numbers as
   * a random source does; and the draw after it is replayed.
   */
  @Test
  void aSeededHoleDrawsAsItsSeedDoesAtRandom() {
    for (Domain<?> domain :
        List.<Domain<?>>of(integers(), bigIntegers(), strings(), doubles(), lists(integers()))) {
      var draws = List.<Domain<?>>of(domain, integers());
      var choices = TypedChoices.untyped(0, 0, 0, 0, 0, 41);
      var replay = Choices.replay(choices);
      var source = new Source(replay);
      source.draw(domain);
      int second = source.draw(integers());
      for (long seed = 1; seed <= 30; seed++) {
        var holed =
            new Source(Choices.holed(replay.drawn(), List.of(first(replay.drawn(), draws, seed))));
        var atRandom = new Source(Choices.random(new java.util.SplittableRandom(seed)));
        assertThat(holed.draw(Spans.Label.DRAW, domain)).isEqualTo(atRandom.draw(domain));
        assertThat(holed.draw(Spans.Label.DRAW, integers())).isEqualTo(second);
      }
    }
  }

  /** With no holes, a replay with holes replays as a replay does: each choice clamped, then 0. */
  @Test
  void withNoHolesItReplays() {
    var small = integers().atLeast(0).atMost(9);
    for (var choices :
        List.of(TypedChoices.untyped(500), TypedChoices.untyped(3), TypedChoices.empty())) {
      var holed = new Source(Choices.holed(choices, List.of()));
      var replayed = new Source(Choices.replay(choices));
      assertThat(holed.draw(small)).isEqualTo(replayed.draw(small));
      assertThat(holed.draw(small)).isEqualTo(replayed.draw(small)).isZero();
    }
  }

  record Pair(int left, int right) {}

  private static final Domain<Pair> PAIRS = domain(integers(), integers(), Pair::new);

  /**
   * A hole whose value has spans of its own is drawn afresh to its end, not to the end of the first
   * span inside it; and a hole inside it, as Parts never makes, is drawn with it.
   */
  @Test
  void aHoleIsDrawnToItsOwnEnd() {
    var draws = List.<Domain<?>>of(PAIRS, integers());
    var replay = Choices.replay(TypedChoices.untyped(5, 6, 7));
    var source = new Source(replay);
    source.draw(PAIRS);
    int second = source.draw(integers());
    var choices = replay.drawn();
    var spans = spans(choices, draws);
    var outer = first(choices, draws, 9L);
    int field = 2;
    assertThat(spans.label(field)).isEqualTo(Spans.Label.FIELD);
    var inner =
        new Choices.Hole(
            spans.from(field), spans.to(field), Spans.Label.FIELD, spans.depth(field), 4L);
    var atRandom = new Source(Choices.random(new java.util.SplittableRandom(9L))).draw(PAIRS);
    for (var holes : List.of(List.of(outer), List.of(outer, inner))) {
      var holed = new Source(Choices.holed(choices, holes));
      assertThat(holed.draw(Spans.Label.DRAW, PAIRS)).isEqualTo(atRandom);
      assertThat(holed.draw(Spans.Label.DRAW, integers())).isEqualTo(second);
    }
  }

  /** A hole that draws no choices, at the very start, ends there. */
  @Test
  void aHoleOfNoChoicesAtTheStart() {
    Domain<Integer> none = domain(each -> 0);
    var draws = List.<Domain<?>>of(none, integers());
    var choices = TypedChoices.untyped(41);
    int second = new Source(Choices.replay(choices)).draw(integers());
    var holed = new Source(Choices.holed(choices, List.of(first(choices, draws, 2L))));
    holed.draw(Spans.Label.DRAW, none);
    assertThat(holed.draw(Spans.Label.DRAW, integers())).isEqualTo(second);
  }

  /** A domain that writes 7 for its byte, as a domain writes once it has leant, then draws it. */
  private static final Domain<Integer> WRITES =
      domain(source -> {
        source.write(7);
        return source.draw(integers().atLeast(0).atMost(255));
      });

  /**
   * What a domain writes is drawn only inside a hole drawn at random: a replay, or a hole drawn as
   * its simplest, draws its own choices.
   */
  @Test
  void onlyAHoleDrawnAtRandomWrites() {
    var choices = TypedChoices.untyped(3);
    var replayed = Choices.holed(choices, List.of());
    assertThat(new Source(replayed).draw(Spans.Label.DRAW, WRITES)).isEqualTo(3);
    var simplest = Choices.holed(choices, List.of(first(choices, List.of(WRITES), null)));
    assertThat(new Source(simplest).draw(Spans.Label.DRAW, WRITES)).isZero();
    var fresh = Choices.holed(choices, List.of(first(choices, List.of(WRITES), 1L)));
    assertThat(new Source(fresh).draw(Spans.Label.DRAW, WRITES)).isEqualTo(7);
  }

  /** A number wider than a choice is replayed outside a hole, as a replay does. */
  @Test
  void aWideNumberIsReplayed() {
    var wide =
        bigIntegers().atLeast(java.math.BigInteger.ZERO).atMost(java.math.BigInteger.TWO.pow(100));
    var choices = TypedChoices.untyped(0, 5);
    var holed = new Source(Choices.holed(choices, List.of())).draw(wide);
    assertThat(holed).isEqualTo(new Source(Choices.replay(choices)).draw(wide));
  }
}
