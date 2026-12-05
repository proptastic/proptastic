package testfirst.refactored;

// snippet: test-first-refactored
/** How many pages a list of items needs, a number of items to a page. */
final class Pages {
  static int count(int items, int perPage) {
    return items == 0 ? 0 : (items - 1) / perPage + 1;
  }
}
// end snippet
