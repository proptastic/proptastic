package deadlock;

import static io.proptastic.Proptastic.lock;

/**
 * London and New York, each guarded by a lock proptastic schedules, and the desk that moves
 * between them.
 */
final class Books implements Booking {
  private final Transfers desk;
  private final Book london = new Book("London", 80, 100, lock("London"));
  private final Book newYork = new Book("NewYork", 80, 100, lock("NewYork"));

  Books(Transfers desk) {
    this.desk = desk;
  }

  // snippet: deadlock-books
  /** Moves {@code quantity} between the books named, on the desk. */
  @Override
  public void move(String from, String to, long quantity) {
    desk.move(named(from), named(to), quantity);
  }

  /** Whether both books are within their limits: the spec's Within. */
  boolean withinLimits() {
    return fits(london) && fits(newYork);
  }

  private static boolean fits(Book book) {
    return book.position() <= book.limit();
  }

  // end snippet

  private Book named(String name) {
    return name.equals("London") ? london : newYork;
  }

  @Override
  public String toString() {
    return "London " + london.position() + ", NewYork " + newYork.position();
  }
}
