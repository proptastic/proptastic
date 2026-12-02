package inherited;

import static org.junit.jupiter.api.Assertions.assertEquals;

import inherited.TradingDesk.Status;
import java.util.List;
import org.junit.jupiter.api.Test;

class TradingDeskTest {
  // snippet: inherited-tests
  @Test
  void anOrderThatFitsIsExecuted() {
    var desk = new TradingDesk(80, 15, 100);
    desk.check("A");
    desk.execute("A");
    assertEquals(95, desk.position());
    assertEquals(List.of("A"), desk.fills());
  }

  @Test
  void anOrderPastTheLimitIsRejected() {
    var desk = new TradingDesk(90, 15, 100);
    desk.check("A");
    assertEquals(Status.REJECTED, desk.status("A"));
  }

  @Test
  void theSecondOrderSeesTheFirst() {
    var desk = new TradingDesk(80, 15, 100);
    desk.check("A");
    desk.execute("A");
    desk.check("B");
    assertEquals(Status.REJECTED, desk.status("B"));
  }
  // end snippet
}
