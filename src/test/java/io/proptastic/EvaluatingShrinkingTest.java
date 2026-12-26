package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.EvalBenchmark.Way;
import io.proptastic.EvalFsub.All;
import io.proptastic.EvalFsubDrawn.Told;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/// "Evaluating Shrinking" (arXiv 2608.09935): how far from the smallest failure shrinking ends, for
/// each property and planted bug of its binary search trees and red-black trees, drawn three ways,
/// and its simply typed lambda calculus and System F with subtyping, drawn two. The programs, the
/// bugs and the properties are written here from "How to Specify It!", textbooks and the paper's
/// printed answers alone, as Rust's are, task for task.
///
/// `PROPTASTIC_CHALLENGE_SEEDS=20` shrinks a failure from that many seeds for each task, and prints
/// a line for each, tab-separated, as Rust's does: the program, the way its inputs are drawn, the
/// property, the bug, the seed, then the verdict, the distances before and after, the runs, the
/// input before and after and its choices; and for a miss a second line, `Further`, with the least
/// change to its choices that would have taken it on, and the choices after it. An ordinary run
/// shrinks a few of the failures Rust's finds.
class EvaluatingShrinkingTest {
  private static final boolean MEASURING = EvalShrinks.MEASURING != null;

  @Test
  void searchTreesOfAnyShapeShrink() {
    new EvalShrinks<>(new EvalBst(), Way.ANY).measure(10);
  }

  @Test
  void validSearchTreesShrink() {
    new EvalShrinks<>(new EvalBst(), Way.VALID).measure(13);
  }

  @Test
  void searchTreesBuiltByInsertsShrink() {
    new EvalShrinks<>(new EvalBst(), Way.BUILT).measure(14);
  }

  @Test
  void redBlackTreesOfAnyShapeShrink() {
    new EvalShrinks<>(new EvalRbt(), Way.ANY).measure(7);
  }

  @Test
  void validRedBlackTreesShrink() {
    new EvalShrinks<>(new EvalRbt(), Way.VALID).measure(7);
  }

  @Test
  void redBlackTreesBuiltByInsertsShrink() {
    new EvalShrinks<>(new EvalRbt(), Way.BUILT).measure(7);
  }

  @Test
  void lambdaTermsOfAnyShapeShrink() {
    new EvalShrinks<>(new EvalStlc(), Way.ANY).measure(13);
  }

  @Test
  void wellTypedLambdaTermsShrink() {
    new EvalShrinks<>(new EvalStlc(), Way.VALID).measure(12);
  }

  /// Only measured, as hardly any term drawn by type has a type: a hundred thousand tries seldom
  /// find a failure, so every day it would shrink nothing.
  @Test
  void systemFTermsOfAnyShapeShrink() {
    if (MEASURING) {
      new EvalShrinks<>(new EvalFsub(), Way.ANY).measure(0);
    }
  }

  @Test
  void wellTypedSystemFTermsShrink() {
    new EvalShrinks<>(new EvalFsub(), Way.VALID).measure(6);
  }

  /// The way a person who measures has each failure found: from Java's own draws.
  @Test
  void aFailureFoundFromASeedShrinksToAnother() {
    var program = new EvalBst();
    var shrinks = new EvalShrinks<>(program, Way.BUILT);
    for (var task : program.tasks()) {
      var ended = Objects.requireNonNull(shrinks.ended(task, 1), task.name());
      assertThat(program.fails(task, ended.before())).as(task.name()).isTrue();
      assertThat(program.fails(task, ended.after())).as(task.name()).isTrue();
    }
  }

  @Test
  void theSearchTreesBugsAreThePapers() {
    var program = new EvalBst();
    assertThat(program.tasks()).hasSize(53);
    assertThat(EvalShrinks.differing(program)).isEmpty();
  }

  /// One printed answer can't fail: it deletes a key the tree doesn't have, which changes nothing,
  /// then says two inserts of one entry into one tree differ. No bug in `insert` alone does that.
  private static final String CANT_FAIL =
      "InsertDelete no_balance_insert_2: ((T (B) (E) 0 0 (E)),1,1,0) passes";

  @Test
  void theRedBlackTreesBugsAreThePapers() {
    var program = new EvalRbt();
    assertThat(program.tasks()).hasSize(58);
    assertThat(program.tasks()).filteredOn(task -> task.printed() != null).hasSize(34);
    assertThat(EvalShrinks.differing(program)).containsExactly(CANT_FAIL);
  }

  /// How large the inputs are that the everyday run looks through for a failure smaller than ours,
  /// and the most a person's asking to measure does: past it a search takes minutes.
  private static final int EVERYDAY_SIZE = 11;

  private static final int MEASURED_SIZE = 18;

  @Test
  void theAnswersWeFoundFailAndNothingSmallerDoes() {
    int most = MEASURING ? MEASURED_SIZE : EVERYDAY_SIZE;
    var program = new EvalRbt(true);
    var unknown = new ArrayList<String>();
    for (var task : program.tasks()) {
      if (task.printed() != null) {
        continue;
      }
      var ours = program.ours(task);
      var found = program.smallest(task, most);
      if (ours.isEmpty()) {
        unknown.add(task.name());
        assertThat(found).as(task.name()).isEmpty();
        continue;
      }
      assertThat(ours).as(task.name()).allMatch(input -> program.fails(task, input));
      int least = program.size(ours.get(0));
      assertThat(ours).as(task.name()).allMatch(input -> program.size(input) == least);
      assertThat(found.isEmpty()).as(task.name()).isEqualTo(least > most);
      assertThat(ours).as(task.name()).containsAll(found);
    }
    // Its smallest failure is past size 38: this bug shows only where the join is under others.
    assertThat(unknown).containsExactly("DeleteValid miscolor_join_1");
  }

  /// Holds that `program` keeps every property its tasks name with no bug planted, on every input
  /// up to `most` in size, so a failure is its bug's.
  private static <I extends EvalDistance.Labels> void isSound(EvalBenchmark<I> program, int most) {
    for (var task : program.tasks()) {
      assertThat(program.smallest(task.sound(), most)).as(task.property()).isEmpty();
    }
  }

  @Test
  void theProgramsWithNoBugNeverFail() {
    isSound(new EvalBst(), 5);
    isSound(new EvalRbt(), 5);
    isSound(new EvalStlc(), 8);
    isSound(new EvalFsub(), 6);
  }

  @Test
  void theLambdaCalculussBugsAreThePapers() {
    var program = new EvalStlc();
    assertThat(program.tasks()).hasSize(20);
    assertThat(EvalShrinks.differing(program)).isEmpty();
  }

  /// What `domain` draws at random from each of a thousand seeds.
  private static <T> List<T> thousand(Domain<T> domain) {
    return IntStream.range(0, 1_000)
        .mapToObj(seed -> new java.util.SplittableRandom(seed))
        .map(random -> new Source(io.proptastic.core.Choices.random(random)).draw(domain))
        .toList();
  }

  @Test
  void aWellTypedDrawAlwaysHasAType() {
    assertThat(thousand(EvalStlcDrawn.terms(Way.VALID))).allMatch(term -> term.type() != null);
  }

  /// So a miss is the shrinker's or the order of the choices, not a failure that can't be drawn.
  @Test
  void theLambdaCalculussAnswersCanBeDrawnBothWays() {
    for (var task : new EvalStlc().tasks()) {
      var printed = Objects.requireNonNull(task.printed());
      assertThat(EvalStlcDrawn.choicesOf(Way.ANY, printed)).as(task.name()).isNotNull();
      assertThat(EvalStlcDrawn.choicesOf(Way.VALID, printed)).as(task.name()).isNotNull();
    }
  }

  /// How large the terms are that are looked through for a failure smaller than the paper's, or one
  /// tied with it that we don't list, every day and measuring: there are 8 million of size 10, the
  /// largest answers', which took a search outside this suite.
  private static final int EVERYDAY_TERM = 6;

  private static final int MEASURED_TERM = 9;

  @Test
  void systemFsBugsAreThePapers() {
    int most = MEASURING ? MEASURED_TERM : EVERYDAY_TERM;
    var program = new EvalFsub();
    assertThat(program.tasks()).hasSize(36);
    for (var task : program.tasks()) {
      var tied = program.ours(task);
      assertThat(tied.get(0)).isEqualTo(task.printed());
      assertThat(tied).as(task.name()).allMatch(term -> program.fails(task, term));
      int least = program.size(tied.get(0));
      assertThat(tied).as(task.name()).allMatch(term -> program.size(term) == least);
      var found = program.smallest(task, most);
      if (least > most) {
        assertThat(found).as(task.name()).isEmpty();
      } else {
        assertThat(found).as(task.name()).containsExactlyInAnyOrderElementsOf(tied);
      }
    }
  }

  @Test
  void aWellTypedDrawOfSystemFAlwaysHasAType() {
    var around = EvalFsubAround.nothing("");
    assertThat(thousand(EvalFsubDrawn.terms(Way.VALID)))
        .allMatch(term -> around.typeOf(term) != null);
  }

  /// Two bugs' answers are six levels deep, where a type that holds itself is drawn five.
  @Test
  void allButTwoOfSystemFsAnswersCanBeDrawnBothWays() {
    var deep = List.of("tsubst_all_no_tshift", "subst_typ_tabs_no_shift");
    assertThat(cantBeDrawn(Way.ANY))
        .containsExactlyInAnyOrder(deep.get(0), deep.get(0), deep.get(1), deep.get(1));
    assertThat(cantBeDrawn(Way.VALID)).isEmpty();
  }

  /// The bugs of the System F tasks whose answers `way` can't draw.
  private static List<String> cantBeDrawn(Way way) {
    return new EvalFsub()
        .tasks().stream()
            .filter(task ->
                EvalFsubSpelled.choicesOf(way, Objects.requireNonNull(task.printed())) == null)
            .map(EvalBenchmark.Task::bug)
            .toList();
  }

  @Test
  void aFunctionAppliedToItsArgumentGivesTheTypeAskedFor() {
    var types = new EvalFsub.Known();
    var around = EvalFsubAround.nothing("").withBound(new EvalFsub.Top());
    for (int size = 0; size <= 3; size++) {
      for (var type : types.types(1, size)) {
        for (var argument : types.types(1, 1)) {
          assertThat(new Told(around, type, 1).functions(argument))
              .allSatisfy(function ->
                  assertThat(((All) function).body().replaced("", 0, argument)).isEqualTo(type));
        }
      }
    }
  }

  private static int apart(String one, String other) {
    return EvalDistance.between(EvalInput.read(one), EvalInput.read(other));
  }

  @Test
  void distancesCountTheLabelsThatChange() {
    assertThat(apart("((T (E) 0 0 (E)),1)", "((T (E) 0 0 (E)),1)")).isZero();
    assertThat(apart("((T (E) 0 0 (E)),1)", "((T (E) 0 0 (E)),2)")).isOne();
    // The empty tree's label becomes the node's, and four more are added.
    assertThat(apart("((E),1)", "((T (E) 0 0 (E)),1)")).isEqualTo(4);
    // A node taken out from between two others leaves the one below in its place.
    var chain = "((T (E) 0 0 (T (E) 1 0 (T (E) 2 0 (E)))),0)";
    assertThat(apart(chain, "((T (E) 0 0 (T (E) 2 0 (E))),0)")).isEqualTo(4);
    // Mirror images are apart, though they're one size: one node goes and another comes.
    var left = "((T (T (E) 0 0 (E)) 1 0 (E)),0)";
    assertThat(apart(left, "((T (E) 0 0 (T (E) 1 0 (E))),0)")).isEqualTo(2);
    assertThat(apart("((T (B) (E) 0 0 (E)),0)", "((T (R) (E) 0 0 (E)),0)")).isOne();
  }

  /// The kind of the least change to `values` that `fails` and is simpler.
  private static String kind(Predicate<long[]> fails, long... values) {
    Predicate<long[]> simpler =
        candidate ->
            candidate.length < values.length
                || (candidate.length == values.length && Arrays.compare(candidate, values) < 0);
    return EvalMoves.closer(values, simpler.and(fails)).kind();
  }

  private static Predicate<long[]> are(long... wanted) {
    return candidate -> Arrays.equals(candidate, wanted);
  }

  @Test
  void theLeastChangeThatFailsIsNamed() {
    assertThat(kind(candidate -> candidate[0] < 5, 5, 0)).isEqualTo("one changed");
    assertThat(kind(are(0, 1), 2, 0)).isEqualTo("two changed");
    assertThat(kind(are(1, 0, 0, 0), 1, 7, 7, 7)).isEqualTo("equals changed together");
    assertThat(kind(are(1, 4), 1, 2, 3)).isEqualTo("a run deleted, one changed");
    assertThat(kind(candidate -> false, 0)).isEqualTo("none found");
  }
}
