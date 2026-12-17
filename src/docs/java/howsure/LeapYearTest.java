package howsure;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;

import io.proptastic.Domain;
import io.proptastic.core.Setting;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The guide's runs, each a step up from the one before: more tries, then other domains, a model
 * that names its cases, and every year.
 */
class LeapYearTest {
  // snippet: how-sure-years
  /** Years from 1 to 3,000. */
  static Domain<Integer> years() {
    return integers().atLeast(1).atMost(3_000);
  }

  // end snippet

  // The rule is wrong on purpose, so each run that follows it may fail, and passes only with the
  // page's seed: the page's runs take it, and the build runs them as it shows them.
  @Tag("failing")
  // snippet: how-sure-follows
  @Test
  void calendarFollowsTheModel() {
    forAll(years()).follows(LeapYearModel.process(), Calendar::isLeap);
  }

  // end snippet

  @Test
  @Tag("failing")
  void tenTries() {
    triesOf(10);
  }

  @Test
  @Tag("failing")
  void aHundredTries() {
    triesOf(100);
  }

  @Test
  @Tag("failing")
  void aThousandTries() {
    triesOf(1_000);
  }

  /** {@link #aThousandTries()} with {@code PROPTASTIC_EXPLAIN=1}. */
  @Test
  @Tag("failing")
  void aThousandTriesExplained() {
    System.setProperty(Setting.EXPLAIN.property(), "1");
    try {
      triesOf(1_000);
    } finally {
      System.clearProperty(Setting.EXPLAIN.property());
    }
  }

  @Test
  @Tag("failing")
  void tenThousandTries() {
    triesOf(10_000);
  }

  /**
   * {@link #calendarFollowsTheModel()} run with {@code PROPTASTIC_TRIES} set, as the page runs it:
   * the same property, so the same draws, stopped after {@code tries}. The variable, not the
   * property, so a failure's rerun line keeps the tries, as the reader's does.
   */
  // The page runs the one test with more tries each time, so this calls it, not a copy: the
  // random stream is keyed on the test's name, and a copy under another name would draw others.
  @SuppressWarnings("JUnitMethodInvoked")
  private void triesOf(int tries) {
    Environment.with(Setting.TRIES.env(), Integer.toString(tries), this::calendarFollowsTheModel);
  }

  // snippet: how-sure-this-century
  /** The years the app is used in: this century's. */
  static Domain<Integer> yearsThisCentury() {
    return integers().atLeast(2001).atMost(2099);
  }

  @Test
  void thisCentury() {
    var model = LeapYearModel.process();
    forAll(yearsThisCentury()).tries(1_000).follows(model, Calendar::isLeap);
  }

  // end snippet

  // It fails, as the page shows: the build runs it only as the page does.
  @Tag("failing")
  // snippet: how-sure-by-rule
  @Test
  void thisCenturyByRule() {
    var model = LeapYearModel.byRule();
    forAll(yearsThisCentury()).tries(1_000).follows(model, Calendar::isLeap);
  }

  // end snippet

  // snippet: how-sure-edges
  /** Years from 1 to 3,000, with the rule's edges drawn one try in 8. */
  static Domain<Integer> yearsAndCenturies() {
    return years().edges(100, 400, 1900, 2000);
  }

  // end snippet

  // It fails, as the page shows: the build runs it only as the page does.
  @Tag("failing")
  // snippet: how-sure-every-case
  @Test
  void everyCase() {
    var model = LeapYearModel.byRule();
    forAll(yearsAndCenturies()).tries(1_000).follows(model, Calendar::isLeap);
  }

  // end snippet

  @Test
  void everyCaseFixed() {
    var model = LeapYearModel.byRule();
    forAll(yearsAndCenturies()).tries(1_000).follows(model, FixedCalendar::isLeap);
  }

  // snippet: how-sure-every-year
  @Test
  void everyYear() {
    var everyYear = IntStream.rangeClosed(1, 3_000).boxed().toList();
    forAll(years())
        .examples(everyYear)
        .tries(0)
        .follows(LeapYearModel.process(), FixedCalendar::isLeap);
  }
  // end snippet
}
