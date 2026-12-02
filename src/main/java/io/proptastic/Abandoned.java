package io.proptastic;

/**
 * Thrown on a thread proptastic runs steps on, to end it when the schedule it's in has ended
 * another way: a deadlock, a failure on another thread, a thread stuck elsewhere.
 */
final class Abandoned extends Error {
  private static final long serialVersionUID = 1L;

  Abandoned() {
    super("the schedule ended", null, false, false);
  }
}
