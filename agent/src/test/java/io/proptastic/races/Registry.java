package io.proptastic.races;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** 5. A ConcurrentHashMap checked, then put: two registrations of one name both succeed. */
public final class Registry {
  private final ConcurrentHashMap<String, Integer> ids = new ConcurrentHashMap<>();
  private final AtomicInteger next = new AtomicInteger();

  public boolean register(String name) {
    if (ids.containsKey(name)) {
      return false;
    }
    ids.put(name, next.incrementAndGet());
    return true;
  }

  @Override
  public String toString() {
    return "ids " + new java.util.TreeMap<>(ids);
  }
}
