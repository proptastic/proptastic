package testfirst.refactor;

// snippet: test-first-pages-before
/** The pages a list needs, as the code said it before the refactor. */
final class PagesBefore {
  static int count(int items, int perPage) {
    return items / perPage + (items % perPage == 0 ? 0 : 1);
  }
}
// end snippet
