package io.proptastic;

import static io.proptastic.EvalTree.EMPTY;
import static io.proptastic.Proptastic.*;

import io.proptastic.EvalBenchmark.Way;
import io.proptastic.EvalInput.Shape;
import io.proptastic.EvalTree.Colour;
import io.proptastic.EvalTree.Entry;
import io.proptastic.core.Choices;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/// The trees drawn three ways, each as a person would write it with proptastic's own domains, and
/// the choices that draw a given tree, to tell whether shrinking could have reached it.
final class EvalTreesDrawn {
  /// A search tree's type as a person has it.
  sealed interface AnyBst permits AnyBst.Empty, AnyBst.Node {
    EvalTree tree();

    record Empty() implements AnyBst {
      @Override
      public EvalTree tree() {
        return EMPTY;
      }
    }

    record Node(AnyBst left, int key, int value, AnyBst right) implements AnyBst {
      @Override
      public EvalTree tree() {
        return EvalTree.node(left.tree(), new Entry(key, value), right.tree());
      }
    }
  }

  /// A red-black tree's type as a person has it.
  sealed interface AnyRbt permits AnyRbt.Empty, AnyRbt.Node {
    EvalTree tree();

    record Empty() implements AnyRbt {
      @Override
      public EvalTree tree() {
        return EMPTY;
      }
    }

    record Node(Colour colour, AnyRbt left, int key, int value, AnyRbt right) implements AnyRbt {
      @Override
      public EvalTree tree() {
        return EvalTree.coloured(colour, left.tree(), new Entry(key, value), right.tree());
      }
    }
  }

  /// How many levels a valid search tree is drawn down to.
  private static final int LEVELS = 5;

  /// How likely a valid search tree goes on at each branch: some 8 nodes in all.
  private static final double GROWS = 0.7;

  /// The most black nodes on a way down a valid red-black tree.
  private static final int TALLEST = 3;

  /// The least and the most a key may be; the first past the second where none is left.
  private record Room(long low, long high) {
    static final Room ALL = new Room(Integer.MIN_VALUE, Integer.MAX_VALUE);

    boolean isNone() {
      return low > high;
    }

    IntegerDomain keys() {
      return integers().atLeast(low).atMost(high);
    }

    Room below(int key) {
      return new Room(low, key - 1L);
    }

    Room above(int key) {
      return new Room(key + 1L, high);
    }

    /// The room for the key over two branches with `height` black nodes on each way down, which
    /// hold at least `2^height - 1` keys each.
    Room middle(int height) {
      long least = (1L << height) - 1;
      return new Room(low + least, high - least);
    }
  }

  /// What a branch of a search tree is told: the room for its keys and how many levels are left.
  private record Branch(Room room, int levels) {}

  /// What a branch of a red-black tree is told: the room for its keys, its height in black nodes,
  /// and whether its top may be red, which it is only where a red one fits.
  private record Part(Room room, int height, boolean mayBeRed) {
    boolean hasChoice() {
      return mayBeRed && !room.middle(height).isNone();
    }

    /// What a branch in `within` is told, under a top that `isRed` or not.
    Part under(boolean isRed, Room within) {
      return isRed ? new Part(within, height, false) : new Part(within, height - 1, true);
    }

    /// The keys for a top that `isRed` or not.
    IntegerDomain keys(boolean isRed) {
      return room.middle(under(isRed, room).height).keys();
    }
  }

  private final EvalTreeProgram program;

  EvalTreesDrawn(EvalTreeProgram program) {
    this.program = program;
  }

  /// What a property of `shape` is given, its trees drawn by `way`: several draws, as its own
  /// arguments would be.
  Domain<EvalInput> inputs(Way way, Shape shape) {
    var tree = trees(way);
    var number = integers();
    return switch (shape.trees() + " " + shape.ints()) {
      case "1 0" -> tree.map(EvalInput::of);
      case "1 1" -> domain(tree, number, EvalInput::of);
      case "1 2" -> domain(tree, number, number, EvalInput::of);
      case "1 3" -> domain(tree, number, number, number, EvalInput::of);
      case "1 4" -> domain(tree, number, number, number, number, EvalInput::of);
      case "2 0" -> domain(tree, tree, EvalInput::of);
      case "2 1" -> domain(tree, tree, number, EvalInput::of);
      case "2 2" -> domain(tree, tree, number, number, EvalInput::of);
      case "3 0" -> domain(tree, tree, tree, EvalInput::of);
      default -> throw new IllegalArgumentException("no property is given " + shape);
    };
  }

  private Domain<EvalTree> trees(Way way) {
    boolean coloured = program.isColoured();
    return switch (way) {
      case ANY ->
          coloured ? any(AnyRbt.class).map(AnyRbt::tree) : any(AnyBst.class).map(AnyBst::tree);
      case VALID -> coloured ? validRbt() : validBst();
      case BUILT -> lists(domain(integers(), integers(), Entry::new)).map(this::built);
    };
  }

  private static Domain<EvalTree> validBst() {
    return recursive(
        new Branch(Room.ALL, LEVELS),
        (told, inner) ->
            domain(source -> {
              var room = told.room;
              if (room.isNone() || told.levels == 0 || !source.flag(GROWS)) {
                return EMPTY;
              }
              var entry = new Entry(source.draw(room.keys()), source.draw(integers()));
              int below = told.levels - 1;
              var left = source.draw(inner.apply(new Branch(room.below(entry.key()), below)));
              var right = source.draw(inner.apply(new Branch(room.above(entry.key()), below)));
              return EvalTree.node(left, entry, right);
            }));
  }

  private static Domain<EvalTree> validRbt() {
    return domain(source -> {
      int height = source.draw(integers().atLeast(0).atMost(TALLEST));
      return source.draw(validRbt(height));
    });
  }

  /// A red-black tree with `height` black nodes on each way down.
  private static Domain<EvalTree> validRbt(int height) {
    return recursive(
        new Part(Room.ALL, height, false),
        (told, inner) ->
            domain(source -> {
              boolean isRed = told.hasChoice() && source.flag(0.5);
              if (!isRed && told.height == 0) {
                return EMPTY;
              }
              var entry = new Entry(source.draw(told.keys(isRed)), source.draw(integers()));
              var lower = told.under(isRed, told.room.below(entry.key()));
              var left = source.draw(inner.apply(lower));
              var higher = told.under(isRed, told.room.above(entry.key()));
              var right = source.draw(inner.apply(higher));
              return EvalTree.coloured(isRed ? Colour.RED : Colour.BLACK, left, entry, right);
            }));
  }

  /// The entries put into an empty tree one by one, by the insert with no bug.
  private EvalTree built(List<Entry> entries) {
    var tree = EMPTY;
    for (var entry : entries) {
      tree = program.insert("", entry, tree);
    }
    return tree;
  }

  /// The simplest choices that draw `input`, its trees by `way`, or null if none do.
  @Nullable TypedChoices choicesOf(Way way, EvalInput input) {
    var domain = inputs(way, new Shape(input.trees().size(), input.ints().size()));
    var spelled = List.of(List.<Long>of());
    for (var tree : input.trees()) {
      spelled = joined(spelled, spellings(way, tree));
    }
    var ints = input.ints().stream().map(number -> spelled(integers(), number)).toList();
    return joined(spelled, List.of(ints)).stream()
        .map(values -> Replayed.of(domain, values))
        .filter(replayed -> replayed.value.equals(input))
        .map(Replayed::choices)
        .min(TypedChoices::shortlex)
        .orElse(null);
  }

  /// Each of `starts` with each of `ends` after it.
  private static List<List<Long>> joined(List<List<Long>> starts, List<List<Long>> ends) {
    var all = new ArrayList<List<Long>>();
    for (var start : starts) {
      for (var end : ends) {
        var one = new ArrayList<>(start);
        one.addAll(end);
        all.add(one);
      }
    }
    return all;
  }

  /// What choices draw, with the choices it read.
  record Replayed<T>(T value, TypedChoices choices) {
    /// What `values` draw, each read under the bound it's drawn with.
    static <T> Replayed<T> of(Domain<T> domain, List<Long> values) {
      return of(domain, values.stream().mapToLong(Long::longValue).toArray());
    }

    static <T> Replayed<T> of(Domain<T> domain, long... values) {
      return of(domain, TypedChoices.untyped(values));
    }

    static <T> Replayed<T> of(Domain<T> domain, TypedChoices from) {
      var choices = Choices.replay(from);
      var value = new Source(choices).draw(domain);
      return new Replayed<>(value, choices.drawn());
    }
  }

  private static long spelled(IntegerDomain domain, int number) {
    return Objects.requireNonNull(domain.plainChoices(number))[0];
  }

  /// Every run of choices `way` might draw `tree` from.
  private List<List<Long>> spellings(Way way, EvalTree tree) {
    if (way == Way.BUILT) {
      return orders(tree.entries()).stream()
          .filter(order -> built(order).equals(tree))
          .map(EvalTreesDrawn::builtSpelled)
          .toList();
    }
    var spelled = new ArrayList<Long>();
    if (way == Way.ANY) {
      anySpelled(tree, spelled);
    } else if (program.isColoured()) {
      int height = EvalRbt.height(tree);
      spelled.add((long) height);
      validSpelled(tree, new Part(Room.ALL, height, false), spelled);
    } else {
      validSpelled(tree, Room.ALL, spelled);
    }
    return List.of(spelled);
  }

  private static void anySpelled(EvalTree tree, List<Long> spelled) {
    if (tree.isEmpty()) {
      spelled.add(0L);
      return;
    }
    spelled.add(1L);
    if (tree.colour() != null) {
      spelled.add(tree.is(Colour.BLACK) ? 1L : 0L);
    }
    anySpelled(tree.left(), spelled);
    spelled.add(spelled(integers(), tree.key()));
    spelled.add(spelled(integers(), tree.value()));
    anySpelled(tree.right(), spelled);
  }

  private static void validSpelled(EvalTree tree, Room room, List<Long> spelled) {
    if (tree.isEmpty()) {
      if (!room.isNone()) {
        spelled.add(0L);
      }
      return;
    }
    spelled.add(1L);
    spelled.add(spelled(room.keys(), tree.key()));
    spelled.add(spelled(integers(), tree.value()));
    validSpelled(tree.left(), room.below(tree.key()), spelled);
    validSpelled(tree.right(), room.above(tree.key()), spelled);
  }

  private static void validSpelled(EvalTree tree, Part told, List<Long> spelled) {
    boolean isRed = tree.is(Colour.RED);
    if (told.hasChoice()) {
      spelled.add(isRed ? 1L : 0L);
    }
    if (!tree.isEmpty()) {
      spelled.add(spelled(told.keys(isRed), tree.key()));
      spelled.add(spelled(integers(), tree.value()));
      validSpelled(tree.left(), told.under(isRed, told.room.below(tree.key())), spelled);
      validSpelled(tree.right(), told.under(isRed, told.room.above(tree.key())), spelled);
    }
  }

  private static List<Long> builtSpelled(List<Entry> entries) {
    var spelled = new ArrayList<Long>();
    for (var entry : entries) {
      spelled.add(1L);
      spelled.add(spelled(integers(), entry.key()));
      spelled.add(spelled(integers(), entry.value()));
    }
    spelled.add(0L);
    return spelled;
  }

  /// Every order of `entries`.
  private static List<List<Entry>> orders(List<Entry> entries) {
    if (entries.isEmpty()) {
      return List.of(List.of());
    }
    var all = new ArrayList<List<Entry>>();
    for (var first : entries) {
      var rest = new ArrayList<>(entries);
      rest.remove(first);
      for (var order : orders(rest)) {
        var one = new ArrayList<>(List.of(first));
        one.addAll(order);
        all.add(one);
      }
    }
    return all;
  }
}
