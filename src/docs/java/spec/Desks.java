package spec;

import java.time.InstantSource;

/** How a test opens a desk on the floor's clock: its constructor. */
@FunctionalInterface
interface Desks {
  ReservationDesk open(InstantSource clock);
}
