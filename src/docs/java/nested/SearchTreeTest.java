package nested;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/recursive.mdx: a search tree whose branches are told which keys are left. */
class SearchTreeTest {
  // snippet: nested-tree
  record Tree(Optional<Tree> left, int key, Optional<Tree> right) {}

  // end snippet

  static Stream<Integer> keys(Optional<Tree> tree) {
    return tree.stream()
        .flatMap(at ->
            Stream.of(keys(at.left()), Stream.of(at.key()), keys(at.right()))
                .flatMap(each -> each));
  }

  // snippet: nested-remove
  static Optional<Tree> remove(Optional<Tree> tree, int key) {
    if (tree.isEmpty()) {
      return tree;
    }
    var t = tree.get();
    if (key < t.key()) {
      return Optional.of(new Tree(remove(t.left(), key), t.key(), t.right()));
    }
    if (key > t.key()) {
      return Optional.of(new Tree(t.left(), t.key(), remove(t.right(), key)));
    }
    return t.left().isPresent() ? t.left() : t.right(); // loses the right branch
  }

  // end snippet

  // snippet: nested-told
  record Keys(int low, int high) {}

  static final Domain<Optional<Tree>> TREES =
      recursive(new Keys(0, 9), SearchTreeTest::tree); // the top may hold any

  static Domain<Optional<Tree>> tree(
      Keys keys, // the ones left for this branch
      Function<Keys, Domain<Optional<Tree>>> inner) {
    return domain(source -> {
      if (keys.low() > keys.high() || !source.draw(booleans())) {
        return Optional.empty();
      }
      int key = source.draw(integers().atLeast(keys.low()).atMost(keys.high()));
      var left = source.draw(inner.apply(new Keys(keys.low(), key - 1)));
      var right = source.draw(inner.apply(new Keys(key + 1, keys.high())));
      return Optional.of(new Tree(left, key, right));
    });
  }

  // end snippet

  @Tag("failing")
  // snippet: nested-only-that-key
  @Test
  void removingAKeyKeepsTheOthers() {
    forAll(TREES, integers().atLeast(0).atMost(9))
        .tries(1_000)
        .check((tree, key) -> {
          var others = keys(tree).filter(each -> !each.equals(key)).toList();
          assertEquals(others, keys(remove(tree, key)).toList());
        });
  }

  // end snippet
}
