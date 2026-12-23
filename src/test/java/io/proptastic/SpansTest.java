package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Objects;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/**
 * Each kind of draw's span tree (decision 108): what a shrinker reads to work on a whole element,
 * record or step. The contract's {@code counterexamples.spans.examples} pins the trees every
 * edition draws; these are the rest, and how a span ends.
 */
class SpansTest {
  record Pair(int left, String right) {}

  sealed interface Shape permits Circle, Square {}

  record Circle(int radius) implements Shape {}

  record Square(int side) implements Shape {}

  /** The span tree {@code domain} draws from {@code choices}, as a property's one draw. */
  private static String spans(Domain<?> domain, String choices) {
    var replay = Choices.spanned(TypedChoices.parse(choices));
    new Source(replay).draw(Spans.Label.DRAW, domain);
    return replay.drawn().spans().text();
  }

  @Test
  void aListsElementsAreEachASpanFromTheirFlag() {
    assertThat(spans(lists(integers()), "1/1 0/4294967295 1/1 2/4294967295 0/1"))
        .isEqualTo("draw[0,5){list[0,5){element[0,2) element[2,4)}}");
  }

  @Test
  void anElementTheLeastSizeDrawsHasNoFlag() {
    assertThat(spans(lists(integers()).ofSize(atLeast(1)), "5/4294967295 1/1 3/4294967295 0/1"))
        .isEqualTo("draw[0,4){list[0,4){element[0,1) element[1,3)}}");
  }

  @Test
  void anEmptyListIsItsFlag() {
    assertThat(spans(lists(integers()), "0/1")).isEqualTo("draw[0,1){list[0,1)}");
  }

  @Test
  void aListOfListsNestsTheirSpans() {
    assertThat(spans(lists(lists(integers())), "1/1 1/1 7/4294967295 0/1 0/1"))
        .isEqualTo("draw[0,5){list[0,5){element[0,4){list[1,4){element[1,3)}}}}");
  }

  @Test
  void aSetsDuplicateKeepsItsSpan() {
    assertThat(spans(sets(integers()), "1/1 3/4294967295 1/1 3/4294967295 0/1"))
        .isEqualTo("draw[0,5){set[0,5){element[0,2) element[2,4)}}");
  }

  @Test
  void aMapsEntryHoldsItsFlagKeyAndValue() {
    assertThat(spans(maps(integers(), integers()), "1/1 0/4294967295 4/4294967295 0/1"))
        .isEqualTo("draw[0,4){map[0,4){entry[0,3)}}");
  }

  @Test
  void aStringsCharactersAreElements() {
    assertThat(spans(strings(), "1/1 0/1112063 1/1 1/1112063 0/1"))
        .isEqualTo("draw[0,5){string[0,5){element[0,2) element[2,4)}}");
  }

  @Test
  void aByteStringsBytesAreElementsAfterItsEdgeFlag() {
    assertThat(spans(bytes(), "0/0 1/1 7/255 0/1"))
        .isEqualTo("draw[0,4){bytes[0,4){element[1,3)}}");
  }

  @Test
  void aRecordByTypeHasAFieldForEachComponent() {
    assertThat(spans(any(Pair.class), "3/4294967295 1/1 2/1112063 0/1"))
        .isEqualTo("draw[0,4){record[0,4){field[0,1) field[1,4){string[1,4){element[1,3)}}}}");
  }

  @Test
  void aSealedTypesSubtypeIsAVariant() {
    assertThat(spans(any(Shape.class), "1/1 4/4294967295"))
        .isEqualTo("draw[0,2){variant[0,2){record[1,2){field[1,2)}}}");
  }

  @Test
  void aFilterHoldsEachValueItDrew() {
    assertThat(
            spans(
                integers().filter(number -> number % 2 == 0),
                "1/4294967295 1/4294967295 3/4294967295"))
        .isEqualTo("draw[0,3){filter[0,3){attempt[0,1) attempt[1,2) attempt[2,3)}}");
  }

  @Test
  void mapFlatMapAndEdgesAddNoSpan() {
    assertThat(spans(integers().map(number -> number + 1), "1/4294967295")).isEqualTo("draw[0,1)");
    assertThat(
            spans(
                integers().atLeast(0).atMost(3).flatMap(size -> lists(integers()).ofSize(size)),
                "1/3 0/4294967295"))
        .isEqualTo("draw[0,2){list[1,2){element[1,2)}}");
    assertThat(spans(integers().edges(7), "0/7 1/4294967295")).isEqualTo("draw[0,2)");
  }

  @Test
  void aStepHoldsItsFlagPickAndArguments() {
    var steps =
        steps(StringBuilder::new)
            .step("add", integers(), (text, number) -> text.append(number))
            .step("clear", text -> text.setLength(0))
            .script()
            .runs();
    assertThat(spans(steps, "1/1 0/1 5/4294967295 1/1 1/1 0/1"))
        .isEqualTo("draw[0,6){steps[0,6){step[0,3){argument[2,3)} step[3,5)}}");
  }

  /** A draw cut short, as a filter's rejection or a byte buffer running out cuts it, ends there. */
  @Test
  void aSpanLeftOpenEndsAfterTheLastChoice() {
    var choices = Choices.spanned(TypedChoices.untyped(1, 2, 3));
    int outer = choices.open(Spans.Label.LIST);
    choices.choice(9);
    choices.open(Spans.Label.ELEMENT);
    choices.choice(9);
    choices.close(outer);
    choices.open(Spans.Label.DRAW);
    choices.choice(9);
    assertThat(choices.spans().text()).isEqualTo("list[0,2){element[1,2)} draw[2,3)");
  }

  @Test
  void theInnermostItemHoldingAChoiceIsFound() {
    var replay = Choices.spanned(TypedChoices.parse("1/1 1/1 7/4294967295 0/1 0/1"));
    new Source(replay).draw(Spans.Label.DRAW, lists(lists(integers())));
    var spans = replay.drawn().spans();
    var items = EnumSet.of(Spans.Label.ELEMENT);
    assertThat(spans.label(spans.innermost(2, items))).isEqualTo(Spans.Label.ELEMENT);
    assertThat(spans.from(spans.innermost(2, items))).isEqualTo(1);
    assertThat(spans.from(spans.innermost(3, items))).isZero();
    assertThat(spans.innermost(4, items)).isEqualTo(-1);
    assertThat(spans.parent(0)).isEqualTo(-1);
  }

  /** Choices written by hand have no spans, and spans aren't part of what's equal. */
  @Test
  void spansAreNotPartOfTheChoices() {
    var replay = Choices.spanned(TypedChoices.parse("0/1"));
    new Source(replay).draw(Spans.Label.DRAW, lists(integers()));
    assertThat(TypedChoices.parse("0/1").spans().size()).isZero();
    assertThat(replay.drawn()).isEqualTo(TypedChoices.parse("0/1"));
    assertThat(replay.drawn().spans().size()).isEqualTo(2);
  }

  /**
   * Drawn at random, a deep value keeps no spans, so a random try draws as fast as without them;
   * replayed for a shrinker, its spans nest: each inside its parent, in the order opened.
   */
  @Test
  void spansReplayedNest() {
    var random = new SplittableRandom(0x5eed);
    var deep = lists(maps(strings(), optionals(any(Shape.class))));
    for (int each = 0; each < 200; each++) {
      var choices = Choices.random(random.split());
      new Source(choices).draw(Spans.Label.DRAW, deep);
      assertThat(choices.drawn().spans().size()).isZero();
      var replayed = Choices.spanned(choices.drawn());
      new Source(replayed).draw(Spans.Label.DRAW, deep);
      assertThat(replayed.drawn()).isEqualTo(choices.drawn());
      var spans = replayed.drawn().spans();
      assertThat(spans.size()).isPositive();
      for (int span = 0; span < spans.size(); span++) {
        int parent = spans.parent(span);
        assertThat(spans.from(span)).isLessThanOrEqualTo(spans.to(span));
        if (parent >= 0) {
          assertThat(parent).isLessThan(span);
          assertThat(spans.from(span)).isBetween(spans.from(parent), spans.to(parent));
          assertThat(spans.to(span)).isLessThanOrEqualTo(spans.to(parent));
        }
      }
    }
  }

  @Test
  void aPathsNamesAreElementsOfAListThatEndsWithThePathThoughADrawFollows() {
    var path = Objects.requireNonNull(paths().plainChoices("a/b"));
    var choices = Arrays.copyOf(path, path.length + 1);
    choices[path.length] = 5;
    var replay = Choices.spanned(TypedChoices.untyped(choices));
    new Source(replay).draw(Spans.Label.DRAW, paths().flatMap(drawn -> integers()));
    assertThat(replay.drawn().spans().text())
        .isEqualTo("draw[0,12){list[1,11){element[1,5) element[5,10)}}");
  }

  @Test
  void aStringsSpanEndsBeforeTheDrawThatFollowsIt() {
    var replay = Choices.spanned(TypedChoices.untyped(1, 1, 5));
    new Source(replay)
        .draw(Spans.Label.DRAW, strings().from("ab").ofLength(2).flatMap(text -> integers()));
    assertThat(replay.drawn().spans().text())
        .isEqualTo("draw[0,3){string[0,2){element[0,1) element[1,2)}}");
  }
}
