package deadlock;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TransferDeskTest {
  // snippet: deadlock-tests
  @Test
  void aMoveTakesFromOneBookAndGivesToTheOther() {
    var london = new Book("London", 80, 100);
    var newYork = new Book("NewYork", 80, 100);
    new TransferDesk().move(london, newYork, 15);
    assertEquals(65, london.position());
    assertEquals(95, newYork.position());
  }

  @Test
  void aMoveThatWouldPassTheLimitDoesNothing() {
    var london = new Book("London", 80, 100);
    var newYork = new Book("NewYork", 90, 100);
    new TransferDesk().move(london, newYork, 15);
    assertEquals(80, london.position());
    assertEquals(90, newYork.position());
  }

  @Test
  void movesGoBothWays() {
    var london = new Book("London", 80, 100);
    var newYork = new Book("NewYork", 80, 100);
    var desk = new TransferDesk();
    desk.move(london, newYork, 15);
    desk.move(newYork, london, 15);
    assertEquals(80, london.position());
    assertEquals(80, newYork.position());
  }
  // end snippet
}
