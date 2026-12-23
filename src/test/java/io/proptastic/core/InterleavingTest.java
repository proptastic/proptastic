package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.core.Interleaving.Event;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * How the locks in an interleaving read: a lock taken and let go with nothing between is one line,
 * and with one lock in all each column names it only the first time.
 */
class InterleavingTest {
  private static final Step DEPOSIT = new Step("deposit", List.of(1));

  private static final List<List<Step>> ONE_THREAD = List.of(List.of(DEPOSIT));

  private static final List<List<Step>> TWO_THREADS = List.of(List.of(DEPOSIT), List.of(DEPOSIT));

  private static String drawn(List<Event> events, List<List<Step>> threads, int locks) {
    return new Interleaving(events, threads, false, List.of(), locks).steps(Show.anywhere());
  }

  private static Event locks(int thread, String lock) {
    return Event.held(thread, "locks", lock);
  }

  private static Event unlocks(int thread, String lock) {
    return Event.held(thread, "unlocks", lock);
  }

  @Test
  void withOneLockItsNamedTheFirstTimeAndTheLastHoldStandsAlone() {
    var events =
        List.of(
            Event.started(0, 1, DEPOSIT),
            locks(0, "\"a\""),
            unlocks(0, "\"a\""),
            locks(0, "\"a\""),
            unlocks(0, "\"a\""),
            locks(0, "\"a\""));
    assertEquals(
        """
        thread 1
        1. deposit(1)
             locks and unlocks "a"
             locks and unlocks
             locks\
        """,
        drawn(events, ONE_THREAD, 1));
  }

  @Test
  void withTwoLocksEveryLineNamesItsLock() {
    var events =
        List.of(
            Event.started(0, 1, DEPOSIT),
            locks(0, "\"a\""),
            unlocks(0, "\"a\""),
            locks(0, "\"a\""),
            unlocks(0, "\"a\""));
    assertEquals(
        """
        thread 1
        1. deposit(1)
             locks and unlocks "a"
             locks and unlocks "a\"\
        """,
        drawn(events, ONE_THREAD, 2));
  }

  @Test
  void aLockIsOneLineOnlyWhenItsOwnThreadLetsThatLockGoNext() {
    var events =
        List.of(
            Event.started(0, 1, DEPOSIT),
            locks(0, "\"a\""),
            Event.answered(0, "true"),
            Event.started(1, 1, DEPOSIT),
            locks(1, "\"a\""),
            unlocks(0, "\"a\""),
            locks(1, "\"b\""),
            unlocks(1, "\"a\""));
    assertEquals(
        """
        thread 1           thread 2
        1. deposit(1)
             locks "a"
           → true
                           1. deposit(1)
                                locks "a"
             unlocks "a"
                                locks "b"
                                unlocks "a\"\
        """,
        drawn(events, TWO_THREADS, 2));
  }

  @Test
  void aLockHeldTwiceIsLetGoTwice() {
    var events =
        List.of(
            Event.started(0, 1, DEPOSIT),
            locks(0, "\"a\""),
            locks(0, "\"a\""),
            Event.detail(0, "waits for \"b\""),
            unlocks(0, "\"a\""),
            unlocks(0, "\"a\""));
    assertEquals(
        """
        thread 1
        1. deposit(1)
             locks "a"
             locks "a"
             waits for "b"
             unlocks "a"
             unlocks "a\"\
        """,
        drawn(events, ONE_THREAD, 2));
  }

  @Test
  void withNothingDoneEachThreadStillHasItsColumn() {
    assertEquals("thread 1   thread 2", drawn(List.of(), List.of(List.of(), List.of()), 0));
  }

  @Test
  void whenEveryStepWentBeforeTheThreadsOnlyThoseAreShown() {
    var interleaving =
        new Interleaving(List.of(), List.of(List.of(), List.of()), false, List.of(DEPOSIT), 0);
    assertEquals("first\n1. deposit(1)", interleaving.steps(Show.anywhere()));
  }

  @Test
  void stepsBeforeTheThreadsComeAboveTheirColumns() {
    var events = List.of(Event.started(0, 1, DEPOSIT));
    var interleaving = new Interleaving(events, ONE_THREAD, false, List.of(DEPOSIT), 0);
    assertEquals(
        """
        first
        1. deposit(1)
        thread 1
        1. deposit(1)\
        """,
        interleaving.steps(Show.anywhere()));
  }
}
