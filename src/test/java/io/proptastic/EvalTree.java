package io.proptastic;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/// The trees the benchmark's programs keep: keys and values in order, each node with a colour in a
/// red-black tree and none in a search tree. Read from the paper's notation, and drawn by it. The
/// empty tree is [#EMPTY], the only one with no branches.
record EvalTree(
    @Nullable Colour colour,
    @Nullable EvalTree left,
    int key,
    int value,
    @Nullable EvalTree right) {
  enum Colour {
    RED,
    BLACK
  }

  /// A key and its value.
  record Entry(int key, int value) implements Comparable<Entry> {
    @Override
    public int compareTo(Entry other) {
      int order = Integer.compare(key, other.key);
      return order == 0 ? Integer.compare(value, other.value) : order;
    }
  }

  static final EvalTree EMPTY = new EvalTree(null, null, 0, 0, null);

  /// A node of a search tree.
  static EvalTree node(EvalTree left, Entry entry, EvalTree right) {
    return coloured(null, left, entry, right);
  }

  static EvalTree coloured(@Nullable Colour colour, EvalTree left, Entry entry, EvalTree right) {
    return new EvalTree(colour, left, entry.key, entry.value, right);
  }

  boolean isEmpty() {
    return left == null;
  }

  /// Whether this has a node on top, of `wanted`.
  boolean is(Colour wanted) {
    return colour == wanted;
  }

  Entry entry() {
    return new Entry(key, value);
  }

  /// The value at `wanted`, or null if it has none.
  @Nullable Integer get(int wanted) {
    if (isEmpty()) {
      return null;
    }
    if (wanted == key) {
      return value;
    }
    return (wanted < key ? left : right).get(wanted);
  }

  /// The entries, left to right.
  List<Entry> entries() {
    var all = new ArrayList<Entry>();
    gather(all);
    return all;
  }

  private void gather(List<Entry> all) {
    if (!isEmpty()) {
      left.gather(all);
      all.add(entry());
      right.gather(all);
    }
  }

  /// Whether every key is above the ones to its left: the order holds in each subtree exactly where
  /// it holds in the whole.
  boolean inOrder() {
    var entries = entries();
    for (int at = 1; at < entries.size(); at++) {
      if (entries.get(at - 1).key >= entries.get(at).key) {
        return false;
      }
    }
    return true;
  }

  /// Adds its labels to `all`.
  void label(EvalDistance.Labelled all) {
    if (isEmpty()) {
      all.leaf("Empty");
      return;
    }
    all.word(
        "Node",
        () -> {
          if (colour != null) {
            all.leaf(colour);
          }
          left.label(all);
          all.leaf(key);
          all.leaf(value);
          right.label(all);
        });
  }

  /// As the paper prints one: `(T (B) (E) 0 0 (E))`, a search tree's with no colour.
  @Override
  public String toString() {
    if (isEmpty()) {
      return "(E)";
    }
    var said = colour == null ? "" : colour == Colour.RED ? "(R) " : "(B) ";
    return "(T " + said + left + " " + key + " " + value + " " + right + ")";
  }

  /// The tree next in `words`.
  static EvalTree read(EvalWords words) {
    words.expect("(");
    var tree = EMPTY;
    if (!words.take().equals("E")) {
      var colour = readColour(words);
      var left = read(words);
      var entry = new Entry(words.number(), words.number());
      tree = coloured(colour, left, entry, read(words));
    }
    words.expect(")");
    return tree;
  }

  private static @Nullable Colour readColour(EvalWords words) {
    var letter = words.peek(1);
    if (!letter.equals("R") && !letter.equals("B")) {
      return null;
    }
    words.expect("(");
    words.expect(letter);
    words.expect(")");
    return letter.equals("R") ? Colour.RED : Colour.BLACK;
  }
}
