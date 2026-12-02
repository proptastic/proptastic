package deadlock;

import static io.proptastic.Proptastic.lock;

/** London and New York, each guarded by a lock proptastic schedules, and the desk between them. */
final class Books {
  private final Transfers desk;
  private final Book london = new Book("London", 80, 100, lock("London"));
  private final Book newYork = new Book("NewYork", 80, 100, lock("NewYork"));

  Books(Transfers desk) {
    this.desk = desk;
  }

  /** Moves {@code quantity} from the book called {@code from} to the one called {@code to}. */
  void move(String from, String to, long quantity) {
    desk.move(named(from), named(to), quantity);
  }

  /** Whether both books are within their limits. */
  boolean withinLimits() {
    return london.position() <= london.limit() && newYork.position() <= newYork.limit();
  }

  private Book named(String name) {
    return name.equals("London") ? london : newYork;
  }
}
