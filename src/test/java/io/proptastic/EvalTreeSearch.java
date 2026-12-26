package io.proptastic;

import io.proptastic.EvalInput.Shape;
import io.proptastic.EvalTree.Colour;
import io.proptastic.EvalTree.Entry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/// The smallest failures, by trying every input in order of size: our own check that a bug is the
/// paper's, whose answers came from a search of the same kind.
///
/// Where the paper has no answer the smallest failures are large, so there the trees' values are
/// all 0. Those bugs only move whole entries or change colours, so a value never decides whether
/// one fails, and a failure with any other value isn't a smallest one.
final class EvalTreeSearch {
  /// What a red-black subtree has to be: how many black nodes are on each way down, and whether its
  /// top may be red. Null for a search tree's.
  private record Form(int height, boolean mayBeRed) {}

  /// Where a subtree's keys are, its size and its form.
  private record Place(int low, int high, int size, @Nullable Form form) {}

  /// A top a subtree may have, with the form its branches then have.
  private record Top(@Nullable Colour colour, @Nullable Form below) {}

  private final boolean coloured;

  /// Whether every value in the trees is 0.
  private final boolean zeroes;

  /// Every valid tree of each size, kept, as larger ones hold them.
  private final Map<Integer, List<EvalTree>> whole = new HashMap<>();

  private final Map<Place, List<EvalTree>> parts = new HashMap<>();

  EvalTreeSearch(boolean coloured, boolean zeroes) {
    this.coloured = coloured;
    this.zeroes = zeroes;
  }

  boolean coloured() {
    return coloured;
  }

  /// The numbers in order of size: 0, 1, -1, 2, -2.
  private static int number(int rank) {
    int half = (rank + 1) / 2;
    return rank % 2 == 1 ? half : -half;
  }

  private static int rank(int number) {
    return 2 * Math.abs(number) - (number > 0 ? 1 : 0);
  }

  /// An input's size: 1 for each node, and each number's place in the order above.
  static int size(EvalInput input) {
    int nodes =
        input.trees().stream()
            .flatMap(tree -> tree.entries().stream())
            .mapToInt(entry -> 1 + rank(entry.key()) + rank(entry.value()))
            .sum();
    return nodes + input.ints().stream().mapToInt(EvalTreeSearch::rank).sum();
  }

  /// Every valid tree of `size`.
  private List<EvalTree> of(int size) {
    var known = whole.get(size);
    if (known != null) {
      return known;
    }
    if (!coloured) {
      return part(new Place(-size, size, size, null));
    }
    // A red-black tree's top is black, and one `height` black nodes deep has as many nodes.
    var all = new ArrayList<EvalTree>();
    for (int height = 0; height <= size; height++) {
      all.addAll(part(new Place(-size, size, size, new Form(height, false))));
    }
    whole.put(size, all);
    return all;
  }

  private List<EvalTree> part(Place asked) {
    int size = asked.size;
    var place = new Place(Math.max(asked.low, -size), Math.min(asked.high, size), size, asked.form);
    var known = parts.get(place);
    if (known != null) {
      return known;
    }
    var trees = new ArrayList<EvalTree>();
    if (size > 0) {
      tops(place.form).forEach(top -> topped(place, top, trees));
    } else if (place.form == null || place.form.height == 0) {
      trees.add(EvalTree.EMPTY);
    }
    trees.trimToSize();
    parts.put(place, trees);
    return trees;
  }

  /// Adds the trees at `place` with `top`.
  private void topped(Place place, Top top, List<EvalTree> trees) {
    for (int key = place.low; key <= place.high; key++) {
      int left = place.size - 1 - rank(key);
      int values = zeroes ? 0 : left;
      for (int value = 0; value <= values; value++) {
        var entry = new Entry(key, number(value));
        for (int onLeft = 0; onLeft <= left - value; onLeft++) {
          var lefts = part(new Place(place.low, key - 1, onLeft, top.below));
          var rights = part(new Place(key + 1, place.high, left - value - onLeft, top.below));
          for (var one : lefts) {
            rights.forEach(other -> trees.add(EvalTree.coloured(top.colour, one, entry, other)));
          }
        }
      }
    }
  }

  /// The tops a subtree of `form` may have.
  private static List<Top> tops(@Nullable Form form) {
    if (form == null) {
      return List.of(new Top(null, null));
    }
    var tops = new ArrayList<Top>();
    if (form.mayBeRed) {
      tops.add(new Top(Colour.RED, new Form(form.height, false)));
    }
    if (form.height > 0) {
      tops.add(new Top(Colour.BLACK, new Form(form.height - 1, true)));
    }
    return tops;
  }

  /// Hands `see` every valid input of `shape` and `size`, one that changes after.
  void each(Shape shape, int size, Consumer<EvalInput> see) {
    filled(shape, size, EvalInput.of(), see);
  }

  /// `input` with `more` parts of `size` in all.
  private void filled(Shape more, int size, EvalInput input, Consumer<EvalInput> see) {
    int parts = more.trees() + more.ints();
    if (parts == 0) {
      see.accept(input);
      return;
    }
    for (int part = parts == 1 ? size : 0; part <= size; part++) {
      if (more.trees() == 0) {
        input.ints().add(number(part));
        filled(new Shape(0, more.ints() - 1), size - part, input, see);
        dropLast(input.ints());
        continue;
      }
      for (var tree : of(part)) {
        input.trees().add(tree);
        filled(new Shape(more.trees() - 1, more.ints()), size - part, input, see);
        dropLast(input.trees());
      }
    }
  }

  private static <T> void dropLast(List<T> list) {
    list.remove(list.size() - 1);
  }
}
