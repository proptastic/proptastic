package io.proptastic;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/// What a property of trees is given: its trees, then its numbers.
record EvalInput(List<EvalTree> trees, List<Integer> ints) implements EvalDistance.Labels {
  /// How many trees and numbers a property is given.
  record Shape(int trees, int ints) {}

  /// The input of `parts`, trees then numbers.
  static EvalInput of(Object... parts) {
    var input = new EvalInput(new ArrayList<>(), new ArrayList<>());
    for (var part : parts) {
      if (part instanceof EvalTree tree) {
        input.trees.add(tree);
      } else {
        input.ints.add((Integer) part);
      }
    }
    return input;
  }

  /// The input the paper prints as `text`.
  static EvalInput read(String text) {
    var words = EvalWords.bracketed(text);
    // A property of one tree alone prints it bare; any other prints a tuple.
    if (text.startsWith("(T")) {
      return of(EvalTree.read(words));
    }
    var input = of();
    words.expect("(");
    while (!words.peek(0).equals(")")) {
      if (words.peek(0).equals("(")) {
        input.trees.add(EvalTree.read(words));
      } else {
        input.ints.add(words.number());
      }
    }
    words.expect(")");
    words.end();
    return input;
  }

  /// This, as it is now, where a search goes on changing it.
  EvalInput copy() {
    return new EvalInput(List.copyOf(trees), List.copyOf(ints));
  }

  @Override
  public void label(EvalDistance.Labelled all) {
    all.word(
        "Input",
        () -> {
          trees.forEach(tree -> tree.label(all));
          ints.forEach(all::leaf);
        });
  }

  @Override
  public String toString() {
    var parts = Stream.concat(trees.stream(), ints.stream()).map(String::valueOf).toList();
    return parts.size() == 1
        ? parts.get(0)
        : parts.stream().collect(Collectors.joining(",", "(", ")"));
  }
}
