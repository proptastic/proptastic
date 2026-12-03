package io.proptastic.races;

/** 1. A lost update: a count with no lock at all. */
public final class Counter {
  private int count;

  public void increment() {
    count = count + 1;
  }

  public int count() {
    return count;
  }

  @Override
  public String toString() {
    return "count " + count;
  }
}
