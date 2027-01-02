package io.proptastic.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * What {@code doctor} found: each finding, what's broken first, the checks with nothing to go by
 * yet, and the run the rest went by.
 *
 * @param waiting the checks that need a run there's no record of
 * @param ranAt when that run's last property started, in milliseconds; none with no run
 */
record Checkup(List<Found> found, List<Check> waiting, OptionalLong ranAt) {
  /**
   * What doctor looks for, in the order it's said (decision 228). A check's name is in scripts and
   * the docs, so it never changes.
   */
  enum Check {
    /** A {@code PROPTASTIC_} setting whose value no property can read. */
    SETTINGS_UNREADABLE,
    /** Proposed examples that don't read. */
    PROPOSALS_UNREADABLE,
    /** No test calls {@code forAll}. */
    NO_PROPERTIES,
    /** Properties in the code, and no run of them on record. */
    NO_RUN,
    /** Test files with properties that no run on record had. */
    NOT_RUN,
    /** A seed in the code or the settings, so every run tries the same inputs. */
    FIXED_SEED,
    /** Tries set from outside to fewer than a property makes by default. */
    FEW_TRIES,
    /** Properties that throw away half or more of what they draw. */
    MANY_DISCARDS,
    /** A few properties that take most of the time. */
    SLOW_PROPERTIES,
    /** Saved inputs no property uses. */
    CORPUS_UNUSED,
    /** Proposed examples, which wait for a person. */
    PROPOSALS_WAITING;

    /** As it's named: {@code many-discards}. */
    String spelled() {
      return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /**
     * Whether it finds what stops proptastic doing what the project asks: that alone fails the
     * command.
     */
    boolean broken() {
      return this == SETTINGS_UNREADABLE || this == PROPOSALS_UNREADABLE;
    }
  }

  /**
   * What fixes a finding.
   *
   * @param command a command to run, whole; empty for an edit, which {@code why} says
   * @param why what it does, or the edit to make
   * @param person whether it's a person's to decide, not an agent's
   */
  record Fix(String command, String why, boolean person) {
    static Fix run(String command, String why) {
      return new Fix(command, why, false);
    }

    static Fix edit(String why) {
      return new Fix("", why, false);
    }
  }

  /** What the last run measured of a property, where the finding is about it. */
  record Measured(
      String property, OptionalLong tries, OptionalLong discarded, OptionalLong durationMs) {
    static Measured named(String property) {
      return new Measured(
          property, OptionalLong.empty(), OptionalLong.empty(), OptionalLong.empty());
    }

    static Measured drawn(String property, long tries, long discarded) {
      return new Measured(
          property, OptionalLong.of(tries), OptionalLong.of(discarded), OptionalLong.empty());
    }

    static Measured took(String property, long durationMs) {
      return new Measured(
          property, OptionalLong.empty(), OptionalLong.empty(), OptionalLong.of(durationMs));
    }
  }

  /** One finding, put together by the check that made it. */
  static final class Found {
    final Check check;
    final String says;

    /** Where it is, as typed from here, and its line where one is known. */
    Optional<String> file = Optional.empty();

    OptionalLong line = OptionalLong.empty();

    /** More, a line each. */
    final List<String> detail = new ArrayList<>();

    /** The test files it's about. */
    final List<String> files = new ArrayList<>();

    /** The properties it's about, the worst first. */
    final List<Measured> properties = new ArrayList<>();

    /** What every property took between them, in milliseconds, when it's about their times. */
    long took;

    Optional<Fix> fix = Optional.empty();

    /** A page of the docs about it. */
    Optional<String> open = Optional.empty();

    Found(Check check, String says) {
      this.check = check;
      this.says = says;
    }

    Found fixedBy(Fix fix) {
      this.fix = Optional.of(fix);
      return this;
    }

    Found at(String file) {
      this.file = Optional.of(file);
      return this;
    }

    Found reading(String page) {
      this.open = Optional.of("https://docs.proptastic.io/" + page);
      return this;
    }
  }

  long broken() {
    return found.stream().filter(each -> each.check.broken()).count();
  }

  long toImprove() {
    return found.size() - broken();
  }

  /** How many checks found nothing. */
  long fine() {
    return Check.values().length - (long) found.size() - waiting.size();
  }

  boolean passes() {
    return broken() == 0;
  }
}
