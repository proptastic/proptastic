package deadlock;

/** The fix: whichever way a move goes, the books are locked in one order, by name. */
public final class OrderedTransferDesk implements Transfers {
  // snippet: deadlock-fix
  /**
   * Moves {@code quantity} from one book to the other, holding both, and
   * always locking the book whose name comes first first.
   */
  @Override
  public void move(Book from, Book to, long quantity) {
    var inOrder = from.name().compareTo(to.name()) < 0;
    var first = inOrder ? from : to;
    var second = inOrder ? to : from;
    first.whileLocked(() -> second.whileLocked(() -> from.giveTo(to, quantity)));
  }
  // end snippet
}
