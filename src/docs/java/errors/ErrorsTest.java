package errors;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/reference/errors.mdx: each mistake the library refuses, with what it says. */
@Tag("failing")
class ErrorsTest {
  // snippet: error-bounds
  @Test
  void aQuantityIsPositive() {
    var lots = integers().atLeast(10).atMost(1);
    forAll(lots).check(lot -> assertThat(lot).isPositive());
  }

  // end snippet

  // snippet: error-regex
  @Test
  void aCodeIsNotAWord() {
    forAll(strings().matching("(?!word)[a-z]{4}"))
        .check(code -> assertThat(code).isNotEqualTo("word"));
  }

  // end snippet

  // snippet: error-allow
  @Test
  void sortingKeepsTheLength() {
    forAll(lists(integers()))
        .allow("size", "long lists are the point")
        .check(xs -> assertThat(xs.stream().sorted()).hasSameSizeAs(xs));
  }

  // end snippet

  // snippet: error-any
  @Test
  void anythingAtAll() {
    forAll(any(Object.class)).check(thing -> assertThat(thing).isNotNull());
  }

  // end snippet

  // snippet: error-threads
  @Test
  void manyHandsOnOneList() {
    var adds = steps(ArrayList<Integer>::new).step("add", list -> list.add(1));
    forAll(adds).threads(16).check();
  }

  // end snippet

  /** Keeps List imported for the page's types. */
  static List<Integer> none() {
    return List.of();
  }
}
