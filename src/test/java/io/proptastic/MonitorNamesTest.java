package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.Test;

/**
 * Points as the agent's rewritten code calls them (decision 65), written out by hand, so the
 * library's scheduler is held to them without the agent: points, monitors, locks, conditions, waits
 * and notifies, on a schedule and off one.
 *
 * <p>The test that runs no schedule; PointsTest, in the integration tier, has those that do.
 */
class MonitorNamesTest {

  /** Two monitors taken in either order, as rewritten: told to proptastic before and after. */
  static final class Transfers {
    private final Object london = new Object();
    private final Object newYork = new Object();

    void move(boolean fromLondon) {
      var first = fromLondon ? london : newYork;
      var second = fromLondon ? newYork : london;
      Points.monitorEnter(first, this);
      synchronized (first) {
        Points.monitorEnter(second, this);
        synchronized (second) {
          Points.monitorExit(second);
        }
        Points.monitorExit(first);
      }
    }
  }

  @Test
  void aMonitorIsNamedByTheFieldThatHoldsItElseByItsClass() {
    var transfers = new Transfers();
    assertThat(Monitors.kind(transfers.london, transfers)).isEqualTo("monitor of Transfers.london");
    assertThat(Monitors.kind(transfers, transfers)).isEqualTo("monitor of Transfers");
    assertThat(Monitors.kind(new Object(), transfers)).isEqualTo("monitor of Object");
    assertThat(Monitors.kind(Holder.SHARED, Holder.class)).isEqualTo("monitor of Holder.SHARED");
    assertThat(Monitors.byClass(new ReentrantLock())).isEqualTo("ReentrantLock");
  }

  /** A static monitor, as {@code synchronized (SHARED)} in static code takes it. */
  static final class Holder {
    static final Object SHARED = new Object();
    private final int size = 1;

    int size() {
      return size;
    }
  }
}
