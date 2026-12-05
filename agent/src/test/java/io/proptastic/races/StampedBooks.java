package io.proptastic.races;

import java.util.concurrent.locks.StampedLock;

/**
 * 11. Two books, each under a {@code StampedLock}: {@code add} writes one under its write lock and
 * {@code total} reads both under their read locks, as they should; {@code move} takes both write
 * locks in the order it's given, so two moves the other way round deadlock.
 */
public final class StampedBooks {
  private final StampedLock londonLock = new StampedLock();
  private final StampedLock newYorkLock = new StampedLock();
  private long london;
  private long newYork;

  public void add(long amount) {
    long stamp = londonLock.writeLock();
    try {
      london += amount;
    } finally {
      londonLock.unlockWrite(stamp);
    }
  }

  public long total() {
    long londonStamp = londonLock.readLock();
    long newYorkStamp = newYorkLock.readLock();
    try {
      return london + newYork;
    } finally {
      newYorkLock.unlockRead(newYorkStamp);
      londonLock.unlockRead(londonStamp);
    }
  }

  public void move(boolean fromLondon) {
    var first = fromLondon ? londonLock : newYorkLock;
    var second = fromLondon ? newYorkLock : londonLock;
    long firstStamp = first.writeLock();
    try {
      long secondStamp = second.writeLock();
      second.unlockWrite(secondStamp);
    } finally {
      first.unlockWrite(firstStamp);
    }
  }

  @Override
  public String toString() {
    return "london " + london + ", new york " + newYork;
  }
}
