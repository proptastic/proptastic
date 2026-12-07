package patterns;

import java.util.Comparator;

/** Tasks in a queue, the most urgent first, and the people they're for. */
final class Tasks {
  private Tasks() {}

  // snippet: by-priority
  /** Lower priorities first: the difference says which is smaller. */
  static final Comparator<Integer> BY_PRIORITY = (one, other) -> one - other;

  // end snippet

  // snippet: email
  /** An email address, the same whatever its case. */
  record Email(String text) {
    @Override
    public boolean equals(Object other) {
      return other instanceof Email that && that.text.equalsIgnoreCase(text);
    }

    @Override
    public int hashCode() {
      return text.hashCode();
    }
  }

  // end snippet
}
