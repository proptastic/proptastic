package deadlock;

/** What the desk's callers use: a move between two books. */
@FunctionalInterface
public interface Transfers {
  void move(Book from, Book to, long quantity);
}
