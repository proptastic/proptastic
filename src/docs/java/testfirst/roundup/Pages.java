package testfirst.roundup;

// snippet: test-first-round-up
/** How many pages a list of items needs, a number of items to a page. */
final class Pages {
  static int count(int items, int perPage) {
    return (items + perPage - 1) / perPage;
  }
}
// end snippet
