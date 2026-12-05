package testfirst.green;

// snippet: test-first-green
/** How many pages a list of items needs, a number of items to a page. */
final class Pages {
  static int count(int items, int perPage) {
    return items / perPage + (items % perPage == 0 ? 0 : 1);
  }
}
// end snippet
