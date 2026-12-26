package io.proptastic;

import java.util.ArrayList;
import java.util.List;

/// How far apart two inputs are: the fewest labels to change, add or take out to turn one's tree
/// into the other's (Zhang and Shasha's tree edit distance, 1989), each edit costing 1.
final class EvalDistance {
  /// What has a tree of labels to compare.
  interface Labels {
    /// Adds its labels to `all`.
    void label(Labelled all);
  }

  /// A labelled tree as its labels, children before parents, and for each the place of the first
  /// leaf under it. A label is a word, a number or a colour.
  static final class Labelled {
    private final List<Object> labels = new ArrayList<>();
    private final List<Integer> firstLeaf = new ArrayList<>();

    private static Labelled of(Labels input) {
      var all = new Labelled();
      input.label(all);
      return all;
    }

    /// Adds the constructor `word`, over what `parts` adds.
    void word(String word, Runnable parts) {
      int from = labels.size();
      parts.run();
      parent(from, word);
    }

    void leaf(Object label) {
      parent(labels.size(), label);
    }

    private void parent(int first, Object label) {
      labels.add(label);
      firstLeaf.add(first);
    }

    /// The places whose subtree starts at a leaf no later place's does: the only ones whose
    /// distances have to be worked out from nothing.
    private List<Integer> keyRoots() {
      var roots = new ArrayList<Integer>();
      for (int at = 0; at < labels.size(); at++) {
        if (firstLeaf.lastIndexOf(firstLeaf.get(at)) == at) {
          roots.add(at);
        }
      }
      return roots;
    }
  }

  private final Labelled one;
  private final Labelled other;

  /// The distance between each pair of subtrees worked out so far, by their tops' places.
  private final int[][] trees;

  private EvalDistance(Labelled one, Labelled other) {
    this.one = one;
    this.other = other;
    this.trees = new int[one.labels.size()][other.labels.size()];
  }

  /// The tree edit distance between `one` and `other`.
  static int between(Labels one, Labels other) {
    var distance = new EvalDistance(Labelled.of(one), Labelled.of(other));
    for (int root : distance.one.keyRoots()) {
      for (int otherRoot : distance.other.keyRoots()) {
        distance.new Forests(root, otherRoot).fill();
      }
    }
    return distance.trees[distance.one.labels.size() - 1][distance.other.labels.size() - 1];
  }

  /// The distances between what is under one top and under another, from their first leaves on.
  private final class Forests {
    private final int from;
    private final int otherFrom;

    /// The distance between the first `x` places of one and the first `y` of the other.
    private final int[][] apart;

    Forests(int root, int otherRoot) {
      from = one.firstLeaf.get(root);
      otherFrom = other.firstLeaf.get(otherRoot);
      apart = new int[root - from + 2][otherRoot - otherFrom + 2];
    }

    /// Fills in `trees` for each pair of subtrees that start where these do.
    void fill() {
      for (int x = 0; x < apart.length; x++) {
        apart[x][0] = x;
      }
      for (int y = 0; y < apart[0].length; y++) {
        apart[0][y] = y;
      }
      for (int x = 1; x < apart.length; x++) {
        for (int y = 1; y < apart[0].length; y++) {
          fill(x, y);
        }
      }
    }

    private void fill(int row, int column) {
      int at = from + row - 1;
      int to = otherFrom + column - 1;
      int first = one.firstLeaf.get(at);
      int otherFirst = other.firstLeaf.get(to);
      int least = Math.min(apart[row - 1][column], apart[row][column - 1]) + 1;
      if (first == from && otherFirst == otherFrom) {
        int changed = one.labels.get(at).equals(other.labels.get(to)) ? 0 : 1;
        apart[row][column] = Math.min(least, apart[row - 1][column - 1] + changed);
        trees[at][to] = apart[row][column];
      } else {
        int before = apart[first - from][otherFirst - otherFrom];
        apart[row][column] = Math.min(least, before + trees[at][to]);
      }
    }
  }
}
