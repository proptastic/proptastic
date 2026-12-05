package io.proptastic.commands;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * How {@code fuzz} shows it's searching, as proptastic-rs's {@code fuzz/live.rs} does where there's
 * no terminal, as there isn't under a build tool: a heartbeat line now and then, {@code fuzz:
 * searching 31m · 2.1M tries · …}, so a CI log shows the job is alive; or nothing, with {@code
 * --progress=none}. A plugin decides once (decision 102), so it never draws the CLI's bar.
 */
public final class Live {
  /** How often a heartbeat line is said when {@code PROPTASTIC_HEARTBEAT} doesn't say. */
  static final Duration HEARTBEAT = Duration.ofSeconds(30);

  /**
   * What the line says: how many tries, the branches reached of loaded when the search is guided,
   * the inputs kept, and what's searched now.
   */
  public record Now(long tries, Optional<long[]> branches, long kept, String searching) {
    static final Now NONE = new Now(0, Optional.empty(), 0, "");

    /** Nothing yet, searching {@code searching}. */
    static Now searching(String searching) {
      return new Now(0, Optional.empty(), 0, searching);
    }
  }

  private final Optional<Duration> every;
  private final Consumer<String> said;
  private final long began = System.nanoTime();
  private long last = began;

  private Live(Optional<Duration> every, Consumer<String> said) {
    this.every = every;
    this.said = said;
  }

  /**
   * The line {@code --progress} or {@code PROPTASTIC_PROGRESS} asks for, said to {@code said}: none
   * for {@code none}, else a heartbeat every {@code PROPTASTIC_HEARTBEAT}, 30s unless it's set, or
   * none for {@code 0}.
   */
  public static Live asked(
      Optional<String> progress, Map<String, String> environment, Consumer<String> said) {
    var asked = progress.or(() -> Optional.ofNullable(environment.get("PROPTASTIC_PROGRESS")));
    var heartbeat = Optional.ofNullable(environment.get("PROPTASTIC_HEARTBEAT"));
    if (asked.filter("none"::equals).isPresent() || heartbeat.filter("0"::equals).isPresent()) {
      return new Live(Optional.empty(), said);
    }
    return new Live(Optional.of(heartbeat.map(Fuzz::duration).orElse(HEARTBEAT)), said);
  }

  /** How long since the search began. */
  public Duration elapsed() {
    return Duration.ofNanos(System.nanoTime() - began);
  }

  /** Says {@code now}, when a heartbeat is due. */
  void show(Now now) {
    if (every.isEmpty()) {
      return;
    }
    long nanos = System.nanoTime();
    if (nanos - last >= every.get().toNanos()) {
      last = nanos;
      said.accept("fuzz: " + line(now));
    }
  }

  String line(Now now) {
    var parts = new ArrayList<String>();
    parts.add("searching " + elapsed(elapsed()));
    parts.add(count(now.tries()) + " tries");
    now.branches()
        .ifPresent(
            branches -> {
              parts.add(
                  Text.thousands(branches[0]) + " of " + Text.thousands(branches[1]) + " branches");
              parts.add(count(now.kept()) + " kept");
            });
    if (!now.searching().isEmpty()) {
      parts.add(now.searching());
    }
    return String.join(" · ", parts);
  }

  /** {@code 31m}, {@code 1h12m}, {@code 45s}, {@code 2.5s}: how long, as a person says it. */
  public static String elapsed(Duration took) {
    long seconds = took.toSeconds();
    if (seconds < 10) {
      long tenths = took.toMillis() / 100;
      return tenths / 10 + "." + tenths % 10 + "s";
    }
    if (seconds < 60) {
      return seconds + "s";
    }
    if (seconds < 3600) {
      return seconds / 60 + "m" + unit(seconds % 60, "s");
    }
    return seconds / 3600 + "h" + unit(seconds % 3600 / 60, "m");
  }

  private static String unit(long amount, String unit) {
    return amount == 0 ? "" : (amount < 10 ? "0" : "") + amount + unit;
  }

  /** A count as a person reads it at a glance: {@code 1,204}, and from a million {@code 2.1M}. */
  public static String count(long count) {
    if (count < 1_000_000) {
      return Text.thousands(count);
    }
    // the decimal the CLI rounds is the double's own value, a tie to the even digit
    var millions = new java.math.BigDecimal(count / 1_000_000.0);
    return millions.setScale(1, java.math.RoundingMode.HALF_EVEN).toPlainString() + "M";
  }
}
