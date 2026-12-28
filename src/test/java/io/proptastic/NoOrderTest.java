package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * What a failure on threads says when no order of their steps fits, read from steps laid out by
 * hand on the schedule's clock, so each shape is the one meant and no thread runs.
 */
class NoOrderTest {
  /** An account the steps withdraw from, which says its balance. */
  static final class Account {
    private long balance = 100;

    boolean withdraw(long amount) {
      if (balance < amount) {
        return false;
      }
      balance -= amount;
      return true;
    }

    @Override
    public String toString() {
      return "balance " + balance;
    }
  }

  private static final Script<Account> SCRIPT =
      steps(Account::new)
          .step("withdraw", longs(), (account, amount) -> record(account.withdraw(amount)))
          .script();

  private static final int WIDE = 200;

  /** `withdraw(amount) → answer` on `thread`, begun and ended at those ticks of the clock. */
  private static Schedule.Call withdraw(
      int thread, long amount, int[] beganAndEnded, boolean answer) {
    return new Schedule.Call(
        thread,
        new Script.Drawn(0, List.of(amount)),
        beganAndEnded[0],
        beganAndEnded[1],
        Outcome.answer(answer));
  }

  private static int[] ticks(int began, int ended) {
    return new int[] {began, ended};
  }

  private static Linearizer<Account> saw(Schedule.Call... calls) {
    return new Linearizer<>(SCRIPT, List.of(), List.of(calls), new Account());
  }

  private static Linearizer.Closest closest(
      List<String> fitted, Schedule.@Nullable Call call, String got) {
    return new Linearizer.Closest(fitted, call, got, null);
  }

  private static Linearizer.Tried stopped(String stopped, String... fitted) {
    return new Linearizer.Tried(List.of(fitted), stopped, false);
  }

  private static Linearizer.Tried ended(String state, String... fitted) {
    return new Linearizer.Tried(List.of(fitted), state, true);
  }

  /** Two withdrawals, the first holding on while the second came and went. */
  private static final Schedule.Call SMALL = withdraw(0, 1, ticks(0, 3), true);

  private static final Schedule.Call LARGE = withdraw(1, 100, ticks(1, 2), true);

  private static String said(
      Linearizer<?> linearizer,
      Linearizer.Closest closest,
      List<Linearizer.Tried> tried,
      int width) {
    return NoOrder.said(linearizer, closest, tried, width);
  }

  @Test
  void withNoOrderKeptTheClosestStandsInForThem() {
    var closest = closest(List.of("withdraw(100) → true"), SMALL, "false");
    assertEquals(
        """
        no order of the threads' steps, one at a time, gives what they saw
          they saw:       thread 1: withdraw(1) → true
                          thread 2: withdraw(100) → true
          one at a time:  withdraw(100) → true, then withdraw(1) → false
          thread 1's withdraw(1) → true began before thread 2's withdraw(100) and ended after it\
        """,
        said(saw(SMALL, LARGE), closest, List.of(), WIDE));
  }

  @Test
  void aClosestOrderThatFittedEveryStepEndsInItsState() {
    var closest = closest(List.of("withdraw(1) → true", "withdraw(100) → true"), null, "balance 0");
    assertEquals(
        """
        no order of the threads' steps, one at a time, gives what they saw
          they saw:          thread 1: withdraw(1) → true
                             thread 2: withdraw(100) → true
          one at a time:     withdraw(1) → true, then withdraw(100) → true, and the state ends as \
        balance 0
          the threads left:  balance 100
          thread 1's withdraw(1) → true began before thread 2's withdraw(100) and ended after it\
        """,
        said(saw(SMALL, LARGE), closest, List.of(), WIDE));
  }

  @Test
  void oneOrderThatEndedMovesEveryOrderOverToTheThreadsLeft() {
    var tried =
        List.of(
            stopped("withdraw(1) → false", "withdraw(100) → true"),
            ended("balance 0", "withdraw(1) → true", "withdraw(100) → true"));
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, WIDE);
    assertEquals(
        """
        no order of the threads' steps, one at a time, gives what they saw
          they saw:          thread 1: withdraw(1) → true
                             thread 2: withdraw(100) → true
          one at a time:     withdraw(1) → true,   then withdraw(100) → true, and the state ends \
        as balance 0
                             withdraw(100) → true, then withdraw(1) → false
          the threads left:  balance 100
          thread 1's withdraw(1) → true began before thread 2's withdraw(100) and ended after it\
        """,
        said);
  }

  @Test
  void anOrderWhoseFirstStepDidntFitStartsWithIt() {
    var tried = List.of(stopped("withdraw(1) → false"), ended("balance 5"));
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, WIDE);
    assertEquals(
        List.of(
            "  one at a time:     withdraw(1) → false",
            "                     the state ends as balance 5"),
        lines(said, 3, 5));
  }

  @Test
  void pastFourOrdersOneMoreIsCountedAsAnOrder() {
    var tried = orders(5);
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, WIDE);
    assertEquals(List.of("                  1 more order tried, none further"), lines(said, 7, 8));
  }

  @Test
  void pastFourOrdersTwoMoreAreCountedAsOrders() {
    var tried = orders(6);
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, WIDE);
    assertEquals(List.of("                  2 more orders tried, none further"), lines(said, 7, 8));
  }

  /** `count` orders, each a withdrawal that fitted then one that didn't. */
  private static List<Linearizer.Tried> orders(int count) {
    return IntStream.range(0, count)
        .mapToObj(order -> stopped("withdraw(" + order + ") → false", "withdraw(100) → true"))
        .toList();
  }

  @Test
  void aColumnIsAsWideAsItsWidestPartWithMoreAfterIt() {
    var tried =
        List.of(
            stopped("withdraw(1000000) → false", "withdraw(9) → true"),
            stopped("withdraw(2) → false", "withdraw(100) → true", "withdraw(3) → true"),
            stopped("withdraw(4) → false", "withdraw(5) → true", "withdraw(60) → true"));
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, WIDE);
    assertEquals(
        List.of(
            "  one at a time:  withdraw(100) → true, then withdraw(3) → true,  then withdraw(2) → false",
            "                  withdraw(5) → true,   then withdraw(60) → true, then withdraw(4) → false",
            "                  withdraw(9) → true,   then withdraw(1000000) → false"),
        lines(said, 3, 6));
  }

  @Test
  void anOrderTooWideBreaksBeforeEachThenThatWouldPassTheRoom() {
    var tried = List.of(stopped("withdraw(1) → false", "withdraw(100) → true"));
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, 50);
    assertEquals(
        List.of(
            "  one at a time:  withdraw(100) → true,",
            "                    then withdraw(1) → false"),
        lines(said, 3, 5));
  }

  @Test
  void anOrderExactlyAsWideAsTheRoomStaysOnItsLine() {
    var tried = List.of(stopped("withdraw(1) → false", "withdraw(100) → true"));
    var line = "withdraw(100) → true, then withdraw(1) → false";
    int key = "one at a time:".length() + 2;
    var fits =
        said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, line.length() + 2 + key);
    var over =
        said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, line.length() + 1 + key);
    assertEquals(List.of("  one at a time:  " + line), lines(fits, 3, 4));
    assertEquals(List.of("  one at a time:  withdraw(100) → true,"), lines(over, 3, 4));
  }

  /** `withdraw(100) → true, then withdraw(1) → false`, and a line one wider once lined up. */
  private static final List<Linearizer.Tried> TWO_ORDERS =
      List.of(
          stopped("withdraw(1) → false", "withdraw(100) → true"),
          stopped("withdraw(60) → false", "withdraw(5) → true"));

  @Test
  void ordersStayLinedUpWhileTheWidestFitsTheRoomExactly() {
    int key = "one at a time:".length() + 2;
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), TWO_ORDERS, 47 + 2 + key);
    assertEquals(
        List.of(
            "  one at a time:  withdraw(100) → true, then withdraw(1) → false",
            "                  withdraw(5) → true,   then withdraw(60) → false"),
        lines(said, 3, 5));
  }

  @Test
  void onceOneOrderPassesTheRoomNoneIsLinedUp() {
    int key = "one at a time:".length() + 2;
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), TWO_ORDERS, 46 + 2 + key);
    assertEquals(
        List.of(
            "  one at a time:  withdraw(100) → true, then withdraw(1) → false",
            "                  withdraw(5) → true, then withdraw(60) → false"),
        lines(said, 3, 5));
  }

  @Test
  void aBrokenOrderKeepsTogetherThePartsThatFillTheRoomExactly() {
    var tried =
        List.of(stopped("withdraw(2) → false", "withdraw(100) → true", "withdraw(3) → true"));
    int key = "one at a time:".length() + 2;
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, 46 + 2 + key);
    assertEquals(
        List.of(
            "  one at a time:  withdraw(100) → true, then withdraw(3) → true,",
            "                    then withdraw(2) → false"),
        lines(said, 3, 5));
  }

  @Test
  void theStateAnOrderEndedInBreaksOntoALineTwoSpacesIn() {
    var tried = List.of(ended("balance 0", "withdraw(1) → true"));
    int key = "the threads left:".length() + 2;
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, 19 + 2 + key);
    assertEquals(
        List.of(
            "  one at a time:     withdraw(1) → true,",
            "                       and the state ends as balance 0"),
        lines(said, 3, 5));
  }

  @Test
  void aStepWiderThanTheRoomIsALineOfItsOwnFromTheStart() {
    var tried = List.of(stopped("withdraw(1) → false", "withdraw(100) → true"));
    var said = said(saw(SMALL, LARGE), closest(List.of(), null, ""), tried, 10);
    assertEquals(
        List.of(
            "  one at a time:  withdraw(100) → true,",
            "                    then withdraw(1) → false"),
        lines(said, 3, 5));
  }

  @Test
  void theStepThatStoppedFittingIsTheOneTheOverlapNames() {
    var early = withdraw(0, 1, ticks(0, 3), true);
    var inside = withdraw(1, 2, ticks(1, 2), true);
    var later = withdraw(2, 100, ticks(4, 7), true);
    var during = withdraw(0, 3, ticks(5, 6), true);
    var closest = closest(List.of(), later, "false");
    var said = said(saw(early, inside, later, during), closest, List.of(), WIDE);
    assertEquals(
        "  thread 3's withdraw(100) → true began before thread 1's withdraw(3) (step 2) and ended"
            + " after it",
        lastLine(said));
  }

  @Test
  void stepsThatOnlyCrossedAreSaidToHaveEndedWhileTheOtherRan() {
    var first = withdraw(0, 1, ticks(0, 2), true);
    var second = withdraw(1, 100, ticks(1, 3), true);
    var said = said(saw(first, second), closest(List.of(), null, ""), List.of(), WIDE);
    assertEquals(
        "  thread 1's withdraw(1) → true began before thread 2's withdraw(100) and ended while it"
            + " ran",
        lastLine(said));
  }

  @Test
  void stepsOneAfterAnotherDependOnMoreThanTheirState() {
    var first = withdraw(0, 1, ticks(0, 1), true);
    var second = withdraw(1, 100, ticks(2, 3), true);
    var said = said(saw(first, second), closest(List.of(), null, ""), List.of(), 1000);
    assertEquals(
        "  no two of the threads' steps overlapped, yet run again in that order they ended"
            + " otherwise: they use something outside their state, such as what every run shares, a"
            + " clock, a random number or the thread they run on",
        lastLine(said));
  }

  @Test
  void aStepBegunAsAnotherEndedDidNotOverlapIt() {
    var first = withdraw(0, 1, ticks(0, 1), true);
    var second = withdraw(1, 100, ticks(1, 2), true);
    var broke = new Linearizer.Closest(List.of(), first, "broke invariant \"even\"", "even");
    var said = said(saw(first, second), broke, List.of(), WIDE);
    assertEquals("  no two of the threads' steps overlapped", lastLine(said));
  }

  @Test
  void anInvariantBrokenPartwayNeedsNothingOutsideTheState() {
    var first = withdraw(0, 1, ticks(0, 1), true);
    var second = withdraw(1, 100, ticks(2, 3), true);
    var broke = new Linearizer.Closest(List.of(), first, "broke invariant \"even\"", "even");
    var said = said(saw(first, second), broke, List.of(), WIDE);
    assertEquals("  no two of the threads' steps overlapped", lastLine(said));
  }

  @Test
  void aSentenceWithNoAndToBreakAtFoldsBetweenWords() {
    var first = withdraw(0, 1, ticks(0, 1), true);
    var second = withdraw(1, 100, ticks(2, 3), true);
    var sees = saw(first, second);
    var folded = said(sees, closest(List.of(), null, ""), List.of(), 81).lines().toList();
    assertEquals(
        List.of(
            "  no two of the threads' steps overlapped, yet run again in that order they ended",
            "  otherwise: they use something outside their state, such as what every run",
            "  shares, a clock, a random number or the thread they run on"),
        folded.subList(folded.size() - 3, folded.size()));
    var narrow = said(sees, closest(List.of(), null, ""), List.of(), 5).lines().toList();
    assertEquals(
        List.of("  the", "  thread", "  they", "  run", "  on"),
        narrow.subList(narrow.size() - 5, narrow.size()));
  }

  @Test
  void theOverlapBreaksBeforeItsAndOnlyOnceItsTooWide() {
    var sentence =
        "thread 1's withdraw(1) → true began before thread 2's withdraw(100) and ended after it";
    var fits =
        said(saw(SMALL, LARGE), closest(List.of(), null, ""), List.of(), sentence.length() + 2);
    var over =
        said(saw(SMALL, LARGE), closest(List.of(), null, ""), List.of(), sentence.length() + 1);
    assertEquals("  " + sentence, lastLine(fits));
    var overLines = over.lines().toList();
    assertEquals(
        List.of(
            "  thread 1's withdraw(1) → true began before thread 2's withdraw(100)",
            "  and ended after it"),
        overLines.subList(overLines.size() - 2, overLines.size()));
  }

  private static List<String> lines(String said, int from, int to) {
    return said.lines().toList().subList(from, to);
  }

  private static String lastLine(String said) {
    var lines = said.lines().toList();
    return lines.get(lines.size() - 1);
  }
}
