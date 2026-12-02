package deadlock;

/** The desk as the guide inherits it: it locks the two books in the order it's given them. */
public final class TransferDesk implements Transfers {
  // snippet: deadlock-desk
  /** Moves {@code quantity} from one book to the other, holding both. */
  @Override
  public void move(Book from, Book to, long quantity) {
    from.whileLocked(() -> to.whileLocked(() -> from.giveTo(to, quantity)));
  }
  // end snippet
}
