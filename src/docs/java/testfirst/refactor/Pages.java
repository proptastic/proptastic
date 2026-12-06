package testfirst.refactor;

// snippet: test-first-refactor
/** How many pages a list of items needs, a number of items to a page. */
final class Pages {
  static int count(int items, int perPage) {
    return (items - 1) / perPage + 1;
  }
}
// end snippet
