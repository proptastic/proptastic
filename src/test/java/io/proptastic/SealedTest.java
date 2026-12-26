package io.proptastic;

import static io.proptastic.DomainsTest.always;
import static io.proptastic.DomainsTest.at;
import static io.proptastic.Proptastic.any;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Sealed types by type, and types that reach themselves. */
class SealedTest {
  sealed interface Shape permits Circle, Square, Kind {}

  record Circle(int radius) implements Shape {}

  record Square(int side) implements Shape {}

  enum Kind implements Shape {
    POINT,
    LINE
  }

  sealed interface Expr permits Num, Neg, Add {}

  record Num(int value) implements Expr {}

  record Neg(Expr inner) implements Expr {}

  record Add(Expr left, Expr right) implements Expr {}

  record Tree(int value, List<Tree> children) {}

  record Chain(int value, Optional<Chain> next) {}

  record Branch(int value, Optional<Branch> left, Optional<Branch> right) {}

  record Shelf(List<Integer> books, Optional<Integer> label, Optional<Shelf> next) {}

  record Folder(Optional<Files> files) {}

  record Files(List<Folder> folders) {}

  record Letter(Optional<Reply> reply) {}

  record Reply(Optional<Letter> letter) {}

  record Hour(Optional<Minute> first, Optional<Minute> second) {}

  record Minute(Optional<Second> first, Optional<Second> second) {}

  record Second(Optional<Hour> first, Optional<Hour> second) {}

  sealed interface Plot permits Wood, Copse {}

  record Wood(Tree tree) implements Plot {}

  record Copse(Tree tree) implements Plot {}

  record Loop(int value, Loop next) {}

  sealed interface Endless permits Twice {}

  record Twice(Endless left, Endless right) implements Endless {}

  @Test
  void aSealedTypeIsOneOfItsSubtypesTheFirstTheSimplest() {
    assertEquals(new Circle(0), at(any(Shape.class)));
    var drawn = draws(any(Shape.class));
    assertThat(share(drawn, Circle.class)).isCloseTo(1.0 / 3, within(0.02));
    assertThat(share(drawn, Square.class)).isCloseTo(1.0 / 3, within(0.02));
    assertThat(share(drawn, Kind.class)).isCloseTo(1.0 / 3, within(0.02));
  }

  @Test
  void aRecursiveSealedTypeEndsAndShrinksToALeaf() {
    assertEquals(new Num(0), at(any(Expr.class)));
    var drawn = draws(any(Expr.class));
    assertThat(drawn.stream().mapToInt(SealedTest::depth).max().orElseThrow())
        .isLessThanOrEqualTo(ByType.DEEP + 1);
    assertThat(drawn).anyMatch(expr -> depth(expr) >= 3);
  }

  @Test
  void aTreeThroughAListEnds() {
    var drawn = draws(any(Tree.class));
    double meanSize = drawn.stream().mapToInt(SealedTest::size).average().orElseThrow();
    assertThat(meanSize).isBetween(2.0, 40.0);
    assertThat(drawn)
        .anyMatch(tree -> tree.children().stream().anyMatch(child -> !child.children().isEmpty()));
    always(any(Chain.class), chain -> chain != null);
  }

  @Test
  void aRecordThatMayHoldItselfTwiceEndsPastFourLevels() {
    var drawn = draws(any(Branch.class));
    assertThat(drawn.stream().mapToInt(SealedTest::depth).max().orElseThrow())
        .isEqualTo(ByType.DEEP + 1);
    assertEquals(new Branch(0, Optional.empty(), Optional.empty()), at(any(Branch.class)));
  }

  @Test
  void anOptionalOfATypeThatHoldsTheRecordAgainIsEmptyPastFourLevels() {
    var drawn = draws(any(Folder.class));
    assertThat(drawn.stream().mapToInt(SealedTest::depth).max().orElseThrow()).isEqualTo(3);
  }

  /** The contract's own cases, which every edition's test holds to. */
  @Test
  void aTypeThatHoldsItselfIsDrawnAsDeepAsTheContractSays() throws IOException {
    var nesting = JsonMapper.shared().readTree(Path.of("contract/v1.json")).at("/nesting");
    assertEquals(nesting.at("/levels").asInt(), ByType.DEEP);
    var longest = new LinkedHashMap<String, Integer>();
    for (var each : nesting.at("/cases")) {
      longest.put(each.at("/types").asString(), each.at("/longest").asInt());
    }
    assertThat(longest)
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                "a record of an integer and two optionals of itself",
                longest(Branch.class, SealedTest::depth),
                "a sum type of an integer, one of itself, and two of itself",
                longest(Expr.class, SealedTest::depth),
                "two records, each of an optional of the other",
                longest(Letter.class, SealedTest::row),
                "three records in a ring, each of one or two optionals of the next",
                longest(Hour.class, SealedTest::row)));
  }

  @Test
  void whatDoesNotHoldTheTypeAgainIsDrawnAsEverPastFourLevels() {
    var deepest = draws(any(Shelf.class)).stream().flatMap(shelf -> fifth(shelf).stream()).toList();
    double books = deepest.stream().mapToInt(shelf -> shelf.books().size()).average().orElseThrow();
    assertThat(books).isCloseTo(7, within(1.0));
    double labelled = deepest.stream().filter(shelf -> shelf.label().isPresent()).count();
    assertThat(labelled / deepest.size()).isCloseTo(0.75, within(0.05));
  }

  @Test
  void aSubtypeThatHoldsAnotherTypesTreeEndsADraw() {
    var drawn = draws(any(Plot.class));
    assertThat(share(drawn, Wood.class)).isCloseTo(0.5, within(0.03));
  }

  @Test
  void aTypeThatHoldsItselfWithNoWayToStopIsRefused() {
    var loop = assertThrows(IllegalArgumentException.class, () -> any(Loop.class));
    assertThat(loop.getMessage())
        .contains("Loop.next is a Loop, which holds itself with no way to stop");
    var endless = assertThrows(IllegalArgumentException.class, () -> any(Endless.class));
    assertThat(endless.getMessage()).contains("Endless permits no subtype that ends a draw");
  }

  private static <T> List<T> draws(Domain<T> domain) {
    var random = new SplittableRandom(7);
    var out = new ArrayList<T>();
    for (int i = 0; i < 4_000; i++) {
      out.add(new Source(Choices.random(random.split())).draw(domain));
    }
    return out;
  }

  private static double share(List<?> drawn, Class<?> type) {
    return (double) drawn.stream().filter(type::isInstance).count() / drawn.size();
  }

  private static int depth(Expr expr) {
    if (expr instanceof Neg neg) {
      return 1 + depth(neg.inner());
    }
    if (expr instanceof Add add) {
      return 1 + Math.max(depth(add.left()), depth(add.right()));
    }
    return 1;
  }

  private static int depth(Branch branch) {
    return 1
        + Math.max(
            branch.left().map(SealedTest::depth).orElse(0),
            branch.right().map(SealedTest::depth).orElse(0));
  }

  /// The shelf four on from the first, where a draw stops, if it went that far.
  private static Optional<Shelf> fifth(Shelf shelf) {
    var at = Optional.of(shelf);
    for (int on = 0; on < ByType.DEEP; on++) {
      at = at.flatMap(Shelf::next);
    }
    return at;
  }

  /// The most of the types, one inside the next, that any draw of `type` holds.
  private static <T> int longest(Class<T> type, ToIntFunction<T> row) {
    return draws(any(type)).stream().mapToInt(row).max().orElseThrow();
  }

  /// How many letters and replies hold one another in a row.
  private static int row(Letter letter) {
    return 1 + letter.reply().map(SealedTest::row).orElse(0);
  }

  private static int row(Reply reply) {
    return 1 + reply.letter().map(SealedTest::row).orElse(0);
  }

  /// How many hours, minutes and seconds hold one another in a row, at most.
  private static int row(Hour hour) {
    return 1 + most(hour.first(), hour.second(), SealedTest::row);
  }

  private static int row(Minute minute) {
    return 1 + most(minute.first(), minute.second(), SealedTest::row);
  }

  private static int row(Second second) {
    return 1 + most(second.first(), second.second(), SealedTest::row);
  }

  private static <T> int most(Optional<T> one, Optional<T> other, ToIntFunction<T> row) {
    return Math.max(one.map(row::applyAsInt).orElse(0), other.map(row::applyAsInt).orElse(0));
  }

  /// How many folders deep a folder goes to one that holds files, itself counted where it does.
  private static int depth(Folder folder) {
    return folder
        .files()
        .map(files -> 1 + files.folders().stream().mapToInt(SealedTest::depth).max().orElse(0))
        .orElse(0);
  }

  private static int size(Tree tree) {
    return 1 + tree.children().stream().mapToInt(SealedTest::size).sum();
  }
}
