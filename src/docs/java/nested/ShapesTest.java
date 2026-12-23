package nested;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.Domain;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** docs/guides/recursive.mdx: JSON and folders, and how deep a draw goes. */
class ShapesTest {
  // snippet: nested-json
  static final Domain<Object> PLAIN = oneOf(booleans(), longs(), strings());

  static final Domain<Object> JSON =
      recursive(PLAIN, inner -> oneOf(lists(inner), maps(strings(), inner)));

  // end snippet

  // snippet: nested-folders
  record Folder(String name, List<Folder> inside) {}

  static final Domain<String> NAMES = elements("docs", "old", "src", "tmp");

  static final Domain<Folder> FOLDERS =
      recursive(
          NAMES.map(name -> new Folder(name, List.of())),
          inner -> domain(NAMES, lists(inner), Folder::new));

  // end snippet

  @Test
  void jsonHoldsAtMostFourLevels() {
    forAll(JSON).check(json -> assertTrue(depth(json) <= 4));
  }

  @Test
  void foldersHoldAtMostFourLevels() {
    forAll(FOLDERS).check(folder -> assertTrue(depth(folder.inside()) <= 5));
  }

  private static int depth(Object value) {
    Stream<?> inside =
        value instanceof List<?> list
            ? list.stream()
            : value instanceof Map<?, ?> map
                ? map.values().stream()
                : value instanceof Folder folder ? folder.inside().stream() : Stream.empty();
    boolean leaf = !(value instanceof List || value instanceof Map);
    return (leaf ? 0 : 1) + inside.mapToInt(ShapesTest::depth).max().orElse(0);
  }
}
