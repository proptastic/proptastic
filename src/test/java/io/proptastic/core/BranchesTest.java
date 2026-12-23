package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Spans.Label;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** A try's choices as the tree its branches make, and that tree read back (decision 207). */
class BranchesTest {
  /** A choice for each open span: what a draw of it alone would be. */
  private static TypedChoices drawn(String choices, SpanScript script) {
    var source = Choices.spanned(TypedChoices.parse(choices));
    script.draw(source);
    return source.drawn();
  }

  private interface SpanScript {
    void draw(Choices choices);
  }

  /**
   * A height, then a branch holding a flag, a key and two branches, the second in a field and with
   * one inside it; then a number past them.
   */
  private static void tree(Choices choices) {
    int draw = choices.open(Label.DRAW);
    choices.choice(3);
    int top = choices.open(Label.BRANCH);
    choices.flag(0.5);
    choices.choice(9);
    int left = choices.open(Label.BRANCH);
    choices.choice(9);
    choices.close(left);
    int field = choices.open(Label.FIELD);
    int right = choices.open(Label.BRANCH);
    choices.choice(9);
    int inmost = choices.open(Label.BRANCH);
    choices.flag(0.5);
    choices.close(inmost);
    choices.close(right);
    choices.close(field);
    choices.close(top);
    choices.choice(9);
    choices.close(draw);
  }

  private static final Branches TREE =
      Branches.of(drawn("2/3 1/1 5/9 3/9 4/9 0/1 8/9", BranchesTest::tree));

  private static List<String> own(Branches tree) {
    return tree.parts().stream().map(part -> part.own().text()).toList();
  }

  @Test
  void eachBranchKeepsWhatItDrewItself() {
    assertThat(own(TREE)).containsExactly("2/3 8/9", "1/1 5/9", "3/9", "4/9", "0/1");
    assertThat(TREE.inside(Branches.TOP)).containsExactly(1, 2, 3, 4);
    assertThat(TREE.inside(3)).containsExactly(4);
    assertThat(IntStream.rangeClosed(1, 4).map(TREE::outer)).containsExactly(0, 1, 1, 3);
    assertThat(TREE.numbers(1)).containsExactly(1);
    assertThat(TREE.numbers(4)).isEmpty();
  }

  @Test
  void aBranchMayBeTheFirstSpanThereIs() {
    var pair =
        Branches.of(
            drawn(
                "1/9 2/9",
                choices -> {
                  int outer = choices.open(Label.BRANCH);
                  choices.choice(9);
                  int inner = choices.open(Label.BRANCH);
                  choices.choice(9);
                  choices.close(inner);
                  choices.close(outer);
                }));

    assertThat(own(pair)).containsExactly("", "1/9", "2/9");
    assertThat(pair.inside(1)).containsExactly(2);
  }

  @Test
  void aBranchTakesAnothersPlace() {
    assertThat(TREE.replaced(3, 4).inside(Branches.TOP)).containsExactly(1, 2, 4);
    assertThat(own(TREE.with(1, 1, was -> was + 1)).get(1)).isEqualTo("1/1 6/9");
  }

  @Test
  void aReplayReadsEachBranchFromItsOwnChoices() {
    var replay = TREE.replay();
    var read = new ArrayList<Long>();
    read.add(replay.choice(3));
    int top = replay.open(Label.BRANCH);
    // the number, held to its bound, though the flag comes first; then no flag is left
    read.add(replay.choice(4));
    read.add(replay.flag(0.5) ? 1L : 0L);
    read.add(replay.choice(9));
    int left = replay.open(Label.BRANCH);
    read.add(replay.choice(9));
    replay.close(left);
    int right = replay.open(Label.BRANCH);
    read.add(replay.choice(9));
    replay.close(right);
    // a third branch, where the tree had two, with one left open inside it
    int third = replay.open(Label.BRANCH);
    assertThat(replay.open(Label.BRANCH)).isEqualTo(third + 1);
    read.add(replay.choice(9));
    replay.close(third);
    replay.close(top);
    read.add(replay.choice(9));
    read.add(replay.choice(9));

    assertThat(read).containsExactly(2L, 4L, 0L, 0L, 3L, 4L, 0L, 8L, 0L);
  }

  /** Every candidate a stage of {@code budget} runs, each passing. */
  private static List<Branches> looked(Branches tree, TypedChoices start, int budget) {
    var ran = new ArrayList<Branches>();
    var test =
        new Shrinker.Test() {
          @Override
          public java.util.Optional<TypedChoices> failing(TypedChoices candidate) {
            return java.util.Optional.empty();
          }

          @Override
          public Shrinker.Ran run(Branches candidate) {
            ran.add(candidate);
            return new Shrinker.Ran(null, false);
          }
        };
    assertThat(tree).isNotNull();
    assertThat(Reshape.reshaped(start, test, budget).runs()).isEqualTo(ran.size());
    return ran;
  }

  @Test
  void aStageStopsAtItsBudget() {
    var start = drawn("2/3 1/1 5/9 3/9 4/9 0/1 8/9", BranchesTest::tree);

    assertThat(looked(TREE, start, 10)).hasSize(10);
    // the height one lower, then with the top branch's flag lowered
    assertThat(own(looked(TREE, start, 2).get(0)).get(0)).isEqualTo("1/3 8/9");
    assertThat(own(looked(TREE, start, 2).get(1)).get(1)).isEqualTo("0/1 5/9");
  }

  /** A branch of two flags and two numbers, both flags low, with a branch of one flag in it. */
  private static void twice(Choices choices) {
    int outer = choices.open(Label.BRANCH);
    choices.flag(0.5);
    choices.choice(9);
    choices.flag(0.5);
    choices.choice(9);
    int inner = choices.open(Label.BRANCH);
    choices.flag(0.5);
    choices.close(inner);
    choices.close(outer);
  }

  @Test
  void onlyABranchsFirstFlagTurnsAndOnlyItsOutersFirstNumberMakesRoom() {
    var start = drawn("0/1 3/9 0/1 4/9 0/1", BranchesTest::twice);

    assertThat(looked(Branches.of(start), start, 5_000).stream().map(BranchesTest::own))
        .containsExactly(
            List.of("", "0/1 3/9 0/1 4/9", "0/1"),
            List.of("", "1/1 3/9 0/1 4/9", "0/1"),
            List.of("", "0/1 3/9 0/1 4/9", "1/1"),
            List.of("", "0/1 4/9 0/1 4/9", "1/1"),
            // the outer branch replaced by the one in it, the parts themselves the same
            List.of("", "0/1 3/9 0/1 4/9", "0/1"),
            List.of("", "0/1 2/9 0/1 4/9", "0/1"));
  }

  @Test
  void aBranchsNumberAt0GoesNoLower() {
    var start = drawn("0/1 0/9 0/1 4/9 0/1", BranchesTest::twice);

    assertThat(looked(Branches.of(start), start, 5_000)).hasSize(5);
  }

  @Test
  void theTopsNumberMakesNoRoom() {
    SpanScript one =
        choices -> {
          choices.choice(9);
          int branch = choices.open(Label.BRANCH);
          choices.flag(0.5);
          choices.close(branch);
        };
    var start = drawn("3/9 0/1", one);

    assertThat(looked(Branches.of(start), start, 5_000).stream().map(BranchesTest::own))
        .containsExactly(
            List.of("2/9", "0/1"),
            List.of("2/9", "1/1"),
            List.of("3/9", "0/1"),
            List.of("3/9", "1/1"));
  }

  @Test
  void aLargeTreeIsGivenUpOn() {
    SpanScript nested =
        choices -> {
          var open = IntStream.range(0, 80).map(each -> choices.open(Label.BRANCH)).toArray();
          assertThat(choices.flag(0.5)).isFalse();
          choices.close(open[0]);
        };
    var start = drawn("0/1", nested);

    assertThat(looked(Branches.of(start), start, 5_000)).hasSize(1_500);
  }

  @Test
  void aTestThatCannotReplayATreeSaysItPassed() {
    var start = drawn("2/3 1/1 5/9 3/9 4/9 0/1 8/9", BranchesTest::tree);
    var test = Shrinker.Test.seeing(candidate -> new Shrinker.Ran(candidate, true));

    var result = Reshape.reshaped(start, test, 10);

    assertThat(List.of(result.runs(), result.steps())).containsExactly(10, 0);
  }
}
