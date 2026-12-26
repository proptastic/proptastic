package io.proptastic;

import static io.proptastic.EvalTree.Colour.BLACK;
import static io.proptastic.EvalTree.Colour.RED;
import static io.proptastic.EvalTree.EMPTY;
import static io.proptastic.EvalTree.coloured;

import io.proptastic.EvalTree.Colour;
import io.proptastic.EvalTree.Entry;
import java.util.List;

/// Red-black trees: Okasaki's insert, and the delete Kahrs gave it, each written from its
/// description, with a bug planted in one place at a time. The bugs are the paper's by name; what
/// each does is worked out from its name and the answers the paper prints.
final class EvalRbt extends EvalTreeProgram {
  /// What [#height] says of a tree that isn't as deep on every way down.
  private static final int UNEVEN = -1;

  /// The smallest failures of the tasks the paper prints none for, every one of the smallest size,
  /// as [EvalTreeSearch] found them.
  private final List<Task<EvalInput>> ours = EvalBenchmark.read("rbt-ours.txt", EvalInput::read);

  EvalRbt() {
    this(false);
  }

  @Override
  public List<EvalInput> ours(Task<EvalInput> task) {
    return EvalBenchmark.answersTo(task, ours);
  }

  /// `zeroes` says whether the trees looked through for the smallest failures hold values of 0
  /// alone.
  EvalRbt(boolean zeroes) {
    super("rbt", new EvalTreeSearch(true, zeroes));
  }

  private static EvalTree red(EvalTree left, Entry entry, EvalTree right) {
    return coloured(RED, left, entry, right);
  }

  private static EvalTree black(EvalTree left, Entry entry, EvalTree right) {
    return coloured(BLACK, left, entry, right);
  }

  private static EvalTree painted(EvalTree tree, Colour colour) {
    return tree.isEmpty() ? EMPTY : coloured(colour, tree.left(), tree.entry(), tree.right());
  }

  /// Whether `tree` is a red-black one: in order, its top black, no red node under a red one, and
  /// as many black nodes on every way down.
  @Override
  boolean valid(EvalTree tree) {
    return !tree.is(RED) && tree.inOrder() && height(tree) != UNEVEN;
  }

  /// How many black nodes are on each way down, if as many are on all, and no red node is under a
  /// red one; else [#UNEVEN].
  static int height(EvalTree tree) {
    if (tree.isEmpty()) {
      return 0;
    }
    int left = height(tree.left());
    if (left == UNEVEN || left != height(tree.right())) {
      return UNEVEN;
    }
    if (tree.is(BLACK)) {
      return left + 1;
    }
    return tree.left().is(RED) || tree.right().is(RED) ? UNEVEN : left;
  }

  @Override
  EvalTree insert(String bug, Entry entry, EvalTree tree) {
    return bug.equals("insert_1")
        ? black(EMPTY, entry, EMPTY)
        : painted(grown(bug, entry, tree), BLACK);
  }

  /// `tree` with `entry` in it, its top perhaps red over a red node.
  private EvalTree grown(String bug, Entry entry, EvalTree tree) {
    if (tree.isEmpty()) {
      return coloured(bug.equals("miscolor_insert") ? BLACK : RED, EMPTY, entry, EMPTY);
    }
    if (entry.key() < tree.key()) {
      return grownLeft(bug, entry, tree);
    }
    if (entry.key() > tree.key()) {
      return grownRight(bug, entry, tree);
    }
    return bug.equals("insert_3")
        ? tree
        : coloured(tree.colour(), tree.left(), entry, tree.right());
  }

  private EvalTree grownLeft(String bug, Entry entry, EvalTree tree) {
    var left = grown(bug, entry, tree.left());
    if (tree.is(RED)) {
      return red(left, tree.entry(), tree.right());
    }
    return bug.equals("no_balance_insert_1")
        ? black(left, tree.entry(), tree.right())
        : balance(bug, left, tree.entry(), tree.right());
  }

  private EvalTree grownRight(String bug, Entry entry, EvalTree tree) {
    if (bug.equals("insert_2")) {
      var replaced = new Entry(tree.key(), entry.value());
      return coloured(tree.colour(), tree.left(), replaced, tree.right());
    }
    if (tree.is(RED)) {
      return red(tree.left(), tree.entry(), grown(bug, entry, tree.right()));
    }
    // The printed answer needs more than no rebalancing: the branch's top is black too, as when the
    // whole insert goes on there, not its inner step.
    return bug.equals("no_balance_insert_2")
        ? black(tree.left(), tree.entry(), insert(bug, entry, tree.right()))
        : balance(bug, tree.left(), tree.entry(), grown(bug, entry, tree.right()));
  }

  /// A black node over `left` and `right`, or, where one of them is a red node over a red one, the
  /// three nodes as a red one over two black. The swaps are planted in the first case.
  private static EvalTree balance(String bug, EvalTree left, Entry entry, EvalTree right) {
    if (left.is(RED) && left.left().is(RED)) {
      return balancedLeft(bug, left, entry, right);
    }
    if (left.is(RED) && left.right().is(RED)) {
      var top = left.right();
      var first = black(left.left(), left.entry(), top.left());
      return red(first, top.entry(), black(top.right(), entry, right));
    }
    if (right.is(RED) && right.left().is(RED)) {
      var top = right.left();
      var last = black(top.right(), right.entry(), right.right());
      return red(black(left, entry, top.left()), top.entry(), last);
    }
    if (right.is(RED) && right.right().is(RED)) {
      var last = painted(right.right(), BLACK);
      return red(black(left, entry, right.left()), right.entry(), last);
    }
    return black(left, entry, right);
  }

  private static EvalTree balancedLeft(String bug, EvalTree left, Entry entry, EvalTree right) {
    var first = left.left();
    var second = first.right();
    var third = left.right();
    return switch (bug) {
      case "swap_bc" ->
          red(black(first.left(), first.entry(), third), left.entry(), black(second, entry, right));
      case "swap_cd" -> red(painted(first, BLACK), left.entry(), black(right, entry, third));
      default -> red(painted(first, BLACK), left.entry(), black(third, entry, right));
    };
  }

  @Override
  EvalTree delete(String bug, int key, EvalTree tree) {
    return painted(without(bug, key, tree), bug.equals("miscolor_delete") ? RED : BLACK);
  }

  /// `tree` without `key`, one black node less deep where its top was black.
  private static EvalTree without(String bug, int key, EvalTree tree) {
    if (tree.isEmpty()) {
      return EMPTY;
    }
    if (key == tree.key()) {
      return join(bug, tree.left(), tree.right());
    }
    boolean isLeft = key < tree.key() != bug.equals("delete_5");
    var side = isLeft ? tree.left() : tree.right();
    var shrunk = without(bug, key, side);
    if (bug.equals("delete_4")) {
      return shrunk;
    }
    if (isLeft) {
      return side.is(BLACK)
          ? balanceLeft(bug, shrunk, tree.entry(), tree.right())
          : red(shrunk, tree.entry(), tree.right());
    }
    return side.is(BLACK)
        ? balanceRight(bug, tree.left(), tree.entry(), shrunk)
        : red(tree.left(), tree.entry(), shrunk);
  }

  /// `left`, one black node short, and `right` under one node.
  private static EvalTree balanceLeft(String bug, EvalTree left, Entry entry, EvalTree right) {
    if (left.is(RED)) {
      return red(painted(left, BLACK), entry, right);
    }
    if (right.is(BLACK)) {
      return balance(bug, left, entry, painted(right, RED));
    }
    needs(right, RED);
    var top = needs(right.left(), BLACK);
    // Painted red, `right`'s right branch gives up the black node its left one lost.
    var colour = bug.equals("miscolor_balLeft") ? BLACK : RED;
    var last = painted(needs(right.right(), BLACK), colour);
    var rest = balance(bug, top.right(), right.entry(), last);
    return red(black(left, entry, top.left()), top.entry(), rest);
  }

  /// `left` and `right`, one black node short, under one node: [#balanceLeft]'s mirror image.
  private static EvalTree balanceRight(String bug, EvalTree left, Entry entry, EvalTree right) {
    if (right.is(RED)) {
      return red(left, entry, painted(right, BLACK));
    }
    if (left.is(BLACK)) {
      return balance(bug, painted(left, RED), entry, right);
    }
    needs(left, RED);
    var top = needs(left.right(), BLACK);
    var colour = bug.equals("miscolor_balRight") ? BLACK : RED;
    var first = painted(needs(left.left(), BLACK), colour);
    var rest = balance(bug, first, left.entry(), top.left());
    return red(rest, top.entry(), black(top.right(), entry, right));
  }

  /// `tree`, which rebalancing has a case for only where it's `colour`.
  private static EvalTree needs(EvalTree tree, Colour colour) {
    if (!tree.is(colour)) {
      throw new NoCase();
    }
    return tree;
  }

  /// Two trees as deep as each other as one, every key of the first below the second's.
  private static EvalTree join(String bug, EvalTree left, EvalTree right) {
    if (left.isEmpty() || right.isEmpty()) {
      return left.isEmpty() ? right : left;
    }
    if (left.is(BLACK) && right.is(RED)) {
      return red(join(bug, left, right.left()), right.entry(), right.right());
    }
    if (left.is(RED) && right.is(BLACK)) {
      return red(left.left(), left.entry(), join(bug, left.right(), right));
    }
    var middle = join(bug, /* left= */ left.right(), /* right= */ right.left());
    if (middle.is(RED)) {
      var first = coloured(joined(bug, left), left.left(), left.entry(), middle.left());
      var last = coloured(joined(bug, left), middle.right(), right.entry(), right.right());
      return red(first, middle.entry(), last);
    }
    if (left.is(RED)) {
      return red(left.left(), left.entry(), red(middle, right.entry(), right.right()));
    }
    var rest = black(middle, right.entry(), right.right());
    return balanceLeft(bug, left.left(), left.entry(), rest);
  }

  /// The colour of the two nodes a join of `left` and a tree of its colour makes under a red one:
  /// theirs.
  private static Colour joined(String bug, EvalTree left) {
    if (left.is(RED)) {
      return bug.equals("miscolor_join_1") ? BLACK : RED;
    }
    return bug.equals("miscolor_join_2") ? RED : BLACK;
  }
}
