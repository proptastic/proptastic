package io.proptastic;

import static io.proptastic.Proptastic.booleans;
import static io.proptastic.Proptastic.domain;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static io.proptastic.Proptastic.recursive;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.Choices;
import io.proptastic.core.Settings;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class RecursiveTest {
  sealed interface Expr {}

  record Num(int value) implements Expr {}

  record Add(Expr left, Expr right) implements Expr {}

  private static final Domain<Expr> NUMBERS = integers().map(Num::new);

  private static final Domain<Expr> SUMS =
      recursive(NUMBERS, inner -> domain(inner, inner, Add::new));

  /** A node of a red-black tree. */
  record Node(boolean red, int key, List<Node> branches) {
    int size() {
      return 1 + branches.stream().mapToInt(Node::size).sum();
    }

    boolean has(int wanted) {
      return key == wanted || branches.stream().anyMatch(each -> each.has(wanted));
    }

    /** Whether {@code wanted} is somewhere below a red node. */
    boolean belowRed(int wanted) {
      return branches.stream().anyMatch(each -> (red && each.has(wanted)) || each.belowRed(wanted));
    }

    @Override
    public String toString() {
      return (red ? "red " : "") + key + (branches.isEmpty() ? "" : " " + branches);
    }
  }

  /** What a branch is told: its keys, the black nodes on every way down, whether it may be red. */
  record Told(int low, int high, int black, boolean mayBeRed) {}

  /** A red-black tree, or none, up to three black nodes high. */
  private static final Domain<Optional<Node>> BALANCED =
      integers()
          .atLeast(0)
          .atMost(3)
          .flatMap(height ->
              recursive(
                  new Told(-1000, 1000, height, false),
                  (told, inner) -> domain(source -> node(source, told, inner))));

  private static Optional<Node> node(
      Source source, Told told, Function<Told, Domain<Optional<Node>>> inner) {
    int least = (1 << told.black()) - 1;
    boolean fits = told.low() + least <= told.high() - least;
    boolean red = told.mayBeRed() && fits && source.draw(booleans());
    if (!red && told.black() == 0) {
      return Optional.empty();
    }
    int below = red ? told.black() : told.black() - 1;
    int room = (1 << below) - 1;
    int key = source.draw(integers().atLeast(told.low() + room).atMost(told.high() - room));
    var left = source.draw(inner.apply(new Told(told.low(), key - 1, below, !red)));
    var right = source.draw(inner.apply(new Told(key + 1, told.high(), below, !red)));
    return Optional.of(
        new Node(red, key, Stream.of(left, right).flatMap(Optional::stream).toList()));
  }

  private static int depth(Expr expr) {
    return expr instanceof Add add ? 1 + Math.max(depth(add.left()), depth(add.right())) : 0;
  }

  private static <T> Stream<T> drawn(Domain<T> domain, int count) {
    var random = new SplittableRandom(7);
    return IntStream.range(0, count)
        .mapToObj(each -> new Source(Choices.random(random.split())).draw(domain));
  }

  private static <T> T replayed(Domain<T> domain, String choices) {
    return new Source(Choices.replay(TypedChoices.parse(choices))).draw(domain);
  }

  @Test
  void aLeafIsTheSimplestAndABranchHoldsMore() {
    assertThat(replayed(SUMS, "0/1 0/9")).isEqualTo(new Num(0));
    assertThat(replayed(SUMS, "1/1 0/1 1/9 0/1 3/9")).isEqualTo(new Add(new Num(1), new Num(2)));
  }

  @Test
  void everyDepthUpToFourIsDrawnAndNoneBelow() {
    assertThat(drawn(SUMS, 2_000).map(RecursiveTest::depth).distinct())
        .containsExactlyInAnyOrder(0, 1, 2, 3, 4);
  }

  @Test
  void aListOfBranchesStaysSmall() {
    Domain<Object> nested =
        recursive(
            integers().map(Object.class::cast), inner -> lists(inner).map(Object.class::cast));

    var leaves = drawn(nested, 1_000).mapToInt(RecursiveTest::leaves).summaryStatistics();

    assertThat(leaves.getAverage()).isBetween(5.0, 200.0);
  }

  private static int leaves(Object value) {
    return value instanceof List<?> list ? list.stream().mapToInt(RecursiveTest::leaves).sum() : 1;
  }

  @Test
  void eachBranchIsASpanOfItsOwn() {
    var choices = Choices.spanned(TypedChoices.parse("1/1 0/1 1/9 0/1 3/9"));
    var unused = new Source(choices).draw(SUMS);

    assertThat(choices.drawn().spans().text())
        .isEqualTo("branch[0,5){record[1,5){field[1,3){branch[1,3)} field[3,5){branch[3,5)}}}");
  }

  @Test
  void eachBranchIsToldWhatItMayBe() {
    var trees = drawn(BALANCED, 500).flatMap(Optional::stream).toList();

    assertThat(trees)
        .allSatisfy(tree -> {
          assertThat(keys(tree)).isSorted().doesNotHaveDuplicates();
          assertThat(noRedBelowRed(tree)).isTrue();
        });
    assertThat(trees).anyMatch(tree -> tree.size() > 7);
  }

  private static List<Integer> keys(Node tree) {
    var before = tree.branches().stream().filter(each -> each.key() < tree.key());
    var after = tree.branches().stream().filter(each -> each.key() > tree.key());
    return Stream.of(
            before.flatMap(each -> keys(each).stream()),
            Stream.of(tree.key()),
            after.flatMap(each -> keys(each).stream()))
        .flatMap(each -> each)
        .toList();
  }

  private static boolean noRedBelowRed(Node tree) {
    return tree.branches().stream()
        .allMatch(each -> !(tree.red() && each.red()) && noRedBelowRed(each));
  }

  @Test
  void aRuleThatNeverEndsSaysSo() {
    Domain<Integer> endless = recursive(1, (told, inner) -> inner.apply(told + 1));

    assertThatThrownBy(() -> replayed(endless, ""))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "recursive() went 100 branches deep, and was told 101 there: draw a value with no"
                + " branches once what it's told runs out");
  }

  /** What the first failure of each of 20 seeds shrinks to, as the runner shrinks it. */
  private static <T> Stream<T> shrunk(Domain<T> domain, Predicate<T> fails) {
    return IntStream.range(0, 20)
        .mapToObj(seed -> {
          var random = new SplittableRandom(seed);
          var start =
              Stream.generate(() -> random.split().nextLong())
                  .map(each -> ran(domain, fails, Choices.random(new SplittableRandom(each))))
                  .filter(Shrinker.Ran::failed)
                  .findFirst()
                  .orElseThrow();
          var replay = Choices.spanned(Objects.requireNonNull(start.drawn()));
          var result = shrink(domain, fails, replay);
          return new Source(Choices.replay(result.choices())).draw(domain);
        });
  }

  private static <T> Shrinker.Result shrink(Domain<T> domain, Predicate<T> fails, Choices start) {
    return Shrinker.shrinkRelated(
        Objects.requireNonNull(ran(domain, fails, start).drawn()),
        Shrinker.Test.replaying(replay -> ran(domain, fails, replay)),
        Settings.SHRINK_BUDGET);
  }

  private static <T> Shrinker.Ran ran(Domain<T> domain, Predicate<T> fails, Choices choices) {
    boolean failed = fails.test(new Source(choices).draw(Spans.Label.DRAW, domain));
    return new Shrinker.Ran(choices.drawn(), failed);
  }

  record Asked(Optional<Node> tree, int key) {}

  private static final Domain<Asked> ASKED = domain(BALANCED, integers(), Asked::new);

  /**
   * A key two levels below the top, under a red node: a tree one level lower has one only if
   * another node turns red, and then holds other keys.
   */
  private static boolean fails(Asked asked) {
    return asked.tree().filter(tree -> tree.size() >= 5 && tree.belowRed(asked.key())).isPresent();
  }

  @Test
  void aBalancedTreeShrinksToTheLowestThatFails() {
    var ends =
        shrunk(ASKED, RecursiveTest::fails).map(asked -> asked.tree().map(Node::size).orElse(0));

    assertThat(ends).hasSize(20).containsOnly(5);
  }

  @Test
  void aRecursiveValuesShrinkTakesTwiceTheBudget() {
    var start = ran(SUMS, sum -> true, Choices.spanned(TypedChoices.parse("1/1 0/1 9/9 0/1 9/9")));
    Predicate<Expr> only = sum -> sum.equals(replayed(SUMS, "1/1 0/1 9/9 0/1 9/9"));

    var result =
        Shrinker.shrinkRelated(
            Objects.requireNonNull(start.drawn()),
            Shrinker.Test.replaying(replay -> ran(SUMS, only, replay)),
            10);

    assertThat(result.runs()).isEqualTo(20);
  }

  @Test
  void itsShapeIsItsLeafsAndItsBranches() {
    assertThat(
            recursive(integers().atLeast(0).atMost(9), inner -> lists(inner).map(List::size))
                .shape())
        .isEqualTo("recursive(integers[0,9],map(lists(inner)[0,100]))");
  }

  /** The contract's own shrinks of the same failure, which every edition's test holds to. */
  @Test
  void aShrinkIsEveryEditionsShrink() throws IOException {
    var shrinks =
        JsonMapper.shared().readTree(Path.of("contract/v1.json")).at("/shrinks/recursive/shrinks");

    assertThat(shrinks).isNotEmpty();
    for (var each : shrinks) {
      var start = Choices.spanned(TypedChoices.parse(each.get("from").asString()));
      var result = shrink(ASKED, RecursiveTest::fails, start);

      assertThat(result.choices().text()).isEqualTo(each.get("found").asString());
      assertThat(List.of(result.runs(), result.steps()))
          .containsExactly(each.get("runs").asInt(), each.get("steps").asInt());
    }
  }

  @Test
  void aSumShrinksToTheBranchThatFails() {
    assertThat(shrunk(SUMS, sum -> sum.toString().contains("value=7")).distinct())
        .containsExactly(new Num(7));
  }
}
