package io.proptastic.races;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * 9. A belt with room for one, a blocking queue: {@code relay} puts a parcel on and takes one off,
 * as it should; {@code placeIfEmpty} checks it's empty, then puts, so two threads both see it
 * empty, and the second waits for room no thread will make.
 */
public final class Belt {
  private final BlockingQueue<String> parcels = new ArrayBlockingQueue<>(1);

  public String relay(String parcel) throws InterruptedException {
    parcels.put(parcel);
    return parcels.take();
  }

  public void placeIfEmpty(String parcel) throws InterruptedException {
    if (parcels.isEmpty()) {
      parcels.put(parcel);
    }
  }

  @Override
  public String toString() {
    return "parcels " + parcels;
  }
}
