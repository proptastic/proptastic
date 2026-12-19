package io.proptastic.core;

import io.proptastic.Internal;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * How sure a pass is, and of what: with no failure in {@code n} independent random draws, the share
 * of inputs drawn the same way that fail is below {@code 1 - 0.05^(1/n)} at 95% confidence, about
 * {@code 3/n} (the rule of three). It's a bound on the domains' distribution only. The inputs code
 * meets in use aren't drawn that way, so it says nothing of them, and the line says "drawn this
 * way" to keep that in view.
 */
@Internal
public final class HowSure {
  /** The confidence the bound is stated at. */
  public static final double CONFIDENCE = 0.95;

  /** The fewest draws from which 3/n is within a tenth of the exact bound. */
  private static final int RULE_OF_THREE_FROM = 20;

  /** The widest a line of the long form is, so it reads in a terminal without wrapping. */
  private static final int WIDTH = 80;

  private HowSure() {}

  /**
   * What a pass counted: a property's tries, a stateful test's runs, or runs on threads; {@code
   * json} is its name in an event's {@code howSure}.
   */
  public enum Unit {
    /** A property's tries, each drawn input counted once. */
    TRIES("try", "tries", "inputs", "tries"),
    /** A stateful test's runs, each a sequence of steps. */
    RUNS("run", "runs", "runs", "runs"),
    /** A stateful test's runs with its steps on threads. */
    THREADED_RUNS("run", "runs", "runs", "threadedRuns");

    /** The unit's name for one of it, {@code try}. */
    public final String one;

    /** The unit's name for more than one, {@code tries}. */
    public final String many;

    /** What each one draws, as the line names it: {@code inputs} drawn this way. */
    public final String drawn;

    /** Its name in an event's {@code howSure}. */
    public final String json;

    Unit(String one, String many, String drawn, String json) {
      this.one = one;
      this.many = many;
      this.drawn = drawn;
      this.json = json;
    }

    /** {@code passed} of the unit, grouped by commas, as the line says it: {@code 1,000 tries}. */
    public String counted(int passed) {
      return Plain.format("%,d %s", passed, passed == 1 ? one : many);
    }
  }

  /**
   * {@code how sure: 0 of 100 tries failed, so under 3% of inputs drawn this way fail it (95%
   * confidence)}, or nothing when no random try ran, as with examples alone.
   */
  public static Optional<String> line(int passed, Unit unit) {
    if (passed <= 0) {
      return Optional.empty();
    }
    return Optional.of(
        Plain.format(
            "  how sure: 0 of %s failed, so under %s%% of %s drawn this way fail it (%d%% confidence)",
            unit.counted(passed), percent(bound(passed)), unit.drawn, confidence()));
  }

  /**
   * What a pass prints of how sure it is: the {@link #line}, the long form under it when {@code
   * PROPTASTIC_EXPLAIN} asks, and, the first time in a run, where the guide to it is. Each line
   * starts with a line break, to follow the claim; nothing when no random try ran.
   */
  public static String told(int passed, Unit unit) {
    var line = line(passed, unit);
    if (line.isEmpty()) {
      return "";
    }
    var lines = new ArrayList<String>();
    lines.add(line.get());
    if (Guides.explain()) {
      lines.addAll(explained(passed, unit));
    }
    Guides.once(Guides.HOW_SURE).ifPresent(lines::add);
    return "\n" + String.join("\n", lines);
  }

  /**
   * The long form: what was counted, how the bound is worked out, what "drawn this way" covers and
   * doesn't, and why shrinking has no part in it.
   */
  public static List<String> explained(int passed, Unit unit) {
    var lines = new ArrayList<>(counted(passed, unit));
    if (unit == Unit.THREADED_RUNS) {
      lines.addAll(
          fact(
              "the schedules",
              "every schedule the first line names was run, in a fixed order, not drawn: that"
                  + " part is a search, not a sample, so it needs no bound. The bound is over"
                  + " the runs."));
    }
    lines.addAll(theBound(passed, unit));
    lines.addAll(drawnThisWay(unit));
    lines.addAll(fact("shrinking", "only runs after a failure, so it has no part in a pass."));
    return lines;
  }

  /** What the bound counts, and what it leaves out. */
  private static List<String> counted(int passed, Unit unit) {
    var each =
        switch (unit) {
          case TRIES -> "";
          case RUNS -> " each a whole sequence of steps,";
          case THREADED_RUNS -> " each a sequence of steps for every thread,";
        };
    return fact(
        "the " + unit.many,
        Plain.format(
            ("%,d, drawn at random,%s and none failed. Examples and corpus entries were chosen, not"
                + " drawn, so they aren't counted."),
            passed,
            each));
  }

  /** The bound, worked out: the exact share, and the rule of three it's close to. */
  private static List<String> theBound(int passed, Unit unit) {
    var exact = exact(bound(passed));
    var all = passed == 1 ? "the one " + unit.one : "all " + unit.counted(passed);
    // A non-breaking space keeps the formula on one line.
    var formula = Plain.format("1\u00a0-\u00a00.05^(1/%d)", passed);
    var rule =
        passed < RULE_OF_THREE_FROM ? "" : Plain.format(", about 3/%d: the rule of three", passed);
    return fact(
        "the bound",
        Plain.format(
            ("if %s%% of %s drawn this way failed, %s would pass only 5%% of the time, and less"
                + " often if more failed. So, at %d%% confidence, under %s%% fail, shown rounded"
                + " up as %s%%. That's %s%s."),
            exact,
            unit.drawn,
            all,
            confidence(),
            exact,
            percent(bound(passed)),
            formula,
            rule));
  }

  /** What "drawn this way" covers, and the edge cases it may not. */
  private static List<String> drawnThisWay(Unit unit) {
    var lines = new ArrayList<String>();
    boolean inputs = unit == Unit.TRIES;
    lines.addAll(fact("drawn this way", inputs ? DRAWN_INPUTS : DRAWN_STEPS));
    lines.addAll(fact("edge cases", inputs ? INPUT_EDGES : STEP_EDGES));
    return lines;
  }

  private static final String DRAWN_INPUTS =
      "from this property's domains, which draw small values and each domain's edges most often."
          + " The bound says nothing of inputs they never draw, nor of how often real use meets"
          + " any input.";

  private static final String INPUT_EDGES =
      "a value outside the domains, or one they seldom draw, may never have been tried: widen"
          + " them, or add it with .edges(…) or .example(…).";

  private static final String DRAWN_STEPS =
      "steps and their arguments as this property draws them. The bound says nothing of"
          + " sequences it never draws, nor of how often real use takes any.";

  private static final String STEP_EDGES =
      "a step or an argument the steps never draw was never tried: the counts on the first line"
          + " say which came up.";

  /**
   * {@code key: text}, wrapped at {@link #WIDTH} with each line after the first indented under the
   * key.
   */
  private static List<String> fact(String key, String text) {
    var lines = new ArrayList<String>();
    var line = new StringBuilder("    " + key + ":");
    for (var word : text.split(" ", -1)) {
      if (line.length() + 1 + word.length() > WIDTH) {
        lines.add(line.toString());
        line = new StringBuilder("     ");
      }
      line.append(' ').append(word.replace('\u00a0', ' '));
    }
    lines.add(line.toString());
    return lines;
  }

  /** The upper bound on the failing share, after {@code passed} draws with no failure. */
  public static double bound(int passed) {
    return 1 - Math.pow(1 - CONFIDENCE, 1.0 / passed);
  }

  /** A share as a percentage, rounded up to two figures so "under" stays true: 0.0295 is 3. */
  public static String percent(double share) {
    return figures(share, 2, RoundingMode.CEILING);
  }

  /** A share as a percentage to three figures, as the long form works it out: 0.029513 is 2.95. */
  public static String exact(double share) {
    return figures(share, 3, RoundingMode.HALF_UP);
  }

  /**
   * {@code too rare, wrong at most 1 time in 2,100; a call needs 1 in 1,000,000,000}: which way a
   * {@code require} label still unsure at the cap leans, as an event's {@code leans} says it
   * ({@code tooRare}, {@code enough} or {@code neither}), how sure the tries got of it, and how
   * sure a call must be (decision 107).
   */
  public static String leaning(String leans, double chance, double certainty) {
    var needs = "a call needs " + oneIn(certainty);
    return switch (leans) {
      case "tooRare" ->
          Plain.format("too rare, wrong at most 1 time in %s; %s", times(chance), needs);
      case "enough" -> Plain.format("enough, wrong at most 1 time in %s; %s", times(chance), needs);
      default -> "neither way yet; " + needs;
    };
  }

  /** {@code 1 in 1,000,000,000}: a chance as one in so many (decision 107). */
  public static String oneIn(double chance) {
    return "1 in " + times(chance);
  }

  /**
   * How many times {@code 1 / chance} is, to two figures with thousands separated, rounded down so
   * it never overstates how rare: 1/2,150 is {@code 2,100}.
   */
  public static String times(double chance) {
    var times =
        BigDecimal.ONE
            .divide(BigDecimal.valueOf(chance), new MathContext(2, RoundingMode.FLOOR))
            .toBigInteger();
    return Plain.format("%,d", times);
  }

  private static String figures(double share, int figures, RoundingMode rounding) {
    var rounded = new BigDecimal(share * 100).round(new MathContext(figures, rounding));
    return rounded.stripTrailingZeros().toPlainString();
  }

  private static long confidence() {
    return Math.round(CONFIDENCE * 100);
  }
}
