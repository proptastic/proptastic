package testfirst.rounddown;

// snippet: test-first-round-down
/** How many pages a list of items needs, a number of items to a page. */
final class Pages {
  static int count(int items, int perPage) {
    return items / perPage;
  }
}
// end snippet
