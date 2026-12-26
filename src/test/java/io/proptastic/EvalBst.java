package io.proptastic;

import static io.proptastic.EvalTree.EMPTY;
import static io.proptastic.EvalTree.node;

import io.proptastic.EvalTree.Entry;

/// Binary search trees, and the eight bugs of "How to Specify It!", each as its prose says but for
/// `insert_2`: see [#insert].
final class EvalBst extends EvalTreeProgram {
  EvalBst() {
    super("bst", new EvalTreeSearch(false, false));
  }

  @Override
  boolean valid(EvalTree tree) {
    return tree.inOrder();
  }

  /// `tree` with `entry` in it.
  ///
  /// The prose's second bug inserts a duplicate, which would also break the trees' order. The paper
  /// has no task where `insert_2` does, and its answers fail only where a key above a node's is
  /// taken for the node's own, so that is the bug here.
  @Override
  EvalTree insert(String bug, Entry entry, EvalTree tree) {
    if (tree.isEmpty() || bug.equals("insert_1")) {
      return node(EMPTY, entry, EMPTY);
    }
    if (entry.key() < tree.key()) {
      return node(insert(bug, entry, tree.left()), tree.entry(), tree.right());
    }
    if (entry.key() > tree.key() && !bug.equals("insert_2")) {
      return node(tree.left(), tree.entry(), insert(bug, entry, tree.right()));
    }
    if (entry.key() == tree.key() && bug.equals("insert_3")) {
      return tree;
    }
    return node(tree.left(), new Entry(tree.key(), entry.value()), tree.right());
  }

  @Override
  EvalTree delete(String bug, int key, EvalTree tree) {
    if (tree.isEmpty()) {
      return EMPTY;
    }
    if (key == tree.key()) {
      return join(tree.left(), tree.right());
    }
    boolean left = key < tree.key() != bug.equals("delete_5");
    var rest = delete(bug, key, left ? tree.left() : tree.right());
    if (bug.equals("delete_4")) {
      return rest;
    }
    return left ? node(rest, tree.entry(), tree.right()) : node(tree.left(), tree.entry(), rest);
  }

  /// Two trees as one, every key of the first below the second's.
  private static EvalTree join(EvalTree left, EvalTree right) {
    if (left.isEmpty() || right.isEmpty()) {
      return left.isEmpty() ? right : left;
    }
    var middle = join(/* left= */ left.right(), /* right= */ right.left());
    return node(left.left(), left.entry(), node(middle, right.entry(), right.right()));
  }

  /// Both trees' entries, the first's value where both have a key.
  @Override
  EvalTree union(String bug, EvalTree one, EvalTree other) {
    if (one.isEmpty() || other.isEmpty()) {
      return one.isEmpty() ? other : one;
    }
    boolean below = one.key() < other.key();
    if (bug.equals("union_6") || (bug.equals("union_7") && below)) {
      var rest = node(union(bug, one.right(), other.left()), other.entry(), other.right());
      return node(one.left(), one.entry(), rest);
    }
    if (bug.equals("union_8") && below) {
      var above = node(above(one.key(), other.left()), other.entry(), other.right());
      return split(bug, one, below(one.key(), other.left()), above);
    }
    if ((bug.equals("union_7") || bug.equals("union_8")) && one.key() > other.key()) {
      return union(bug, other, one);
    }
    return split(bug, one, below(one.key(), other), above(one.key(), other));
  }

  /// `one` with `below` in its left branch and `above` in its right.
  private EvalTree split(String bug, EvalTree one, EvalTree below, EvalTree above) {
    return node(union(bug, one.left(), below), one.entry(), union(bug, one.right(), above));
  }

  /// The part of `tree` whose keys are below `key`.
  private static EvalTree below(int key, EvalTree tree) {
    if (tree.isEmpty()) {
      return EMPTY;
    }
    var left = below(key, tree.left());
    return tree.key() < key ? node(left, tree.entry(), below(key, tree.right())) : left;
  }

  /// The part of `tree` whose keys are above `key`.
  private static EvalTree above(int key, EvalTree tree) {
    if (tree.isEmpty()) {
      return EMPTY;
    }
    var right = above(key, tree.right());
    return tree.key() > key ? node(above(key, tree.left()), tree.entry(), right) : right;
  }
}
