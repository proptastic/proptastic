package io.proptastic.core;

import static io.proptastic.core.Colour.AMBER;
import static io.proptastic.core.Colour.BOLD;
import static io.proptastic.core.Colour.CYAN;
import static io.proptastic.core.Colour.DIM;
import static io.proptastic.core.Colour.GREEN;
import static io.proptastic.core.Colour.RED;
import static io.proptastic.core.Colour.code;
import static io.proptastic.core.Colour.painted;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The lines proptastic prints, each shape as {@link Colour} paints it. A line of no shape here,
 * such as a check's own message, is left as it is.
 */
final class Shapes {
  private Shapes() {}

  /** A fact under the header: {@code shrunk counterexample: xs = [0, 0]}, keys right-aligned. */
  static final Pattern FACT =
      Pattern.compile(
          "^(?<indent> {2,})(?<key>shrunk counterexample|counterexample|pin it|replay|rerun|shrunk steps"
              + "|saved|failed at):(?<value>.*)$");

  /** A value and the comment after it: {@code order = new Order(0, 1, 1) // Order(…)}. */
  static final Pattern COMMENT = Pattern.compile("^(?<value>.*?)(?<comment>  // .*)$");

  /**
   * {@code sortKeepsSize failed after 2 tries (seed 0x1ba2e4772f7cf8cc)}, or on a replay token's
   * input, which no seed drew.
   */
  private static final Pattern HEADER =
      Pattern.compile(
          "^(?<test>\\S.*?) (?<failed>failed) (?:on the replayed input|(?:after [\\d,]+"
              + " tr(?:y|ies)|on example .+?) \\(seed (?<seed>0x[0-9a-f]+)\\))$");

  /** {@code does not follow model Trading.reserve 0.1.0 (Lean)}. */
  private static final Pattern VERDICT =
      Pattern.compile(
          "^(?<verdict>does not follow) (?:model|spec) (?<name>\\S+)"
              + "(?: (?<version>(?:graph )?\\S+))? \\([^)]*\\)$");

  /** {@code followed spec Reserve sha256:a125e337 on 100 runs (TLC: …) · actions …}. */
  private static final Pattern FOLLOWED =
      Pattern.compile(
          "^(?<followed>followed) (?:model|spec) (?<name>\\S+)(?: (?<version>(?:graph )?\\S+))?"
              + " on [\\d,]+ (?:tr(?:y|ies)|runs?) .*$");

  /** {@code passed on 2 threads, 100 runs (every schedule with up to 2 preemptions: 4,812) · …}. */
  private static final Pattern PASSED_ON_THREADS =
      Pattern.compile(
          "^(?<passed>passed) on (?<threads>[\\d,]+ threads?), [\\d,]+ runs? \\((?<searched>.*?)\\)"
              + " · .*$");

  /** {@code how sure: 0 of 100 tries failed, so under 3% of inputs drawn this way fail it …}. */
  private static final Pattern HOW_SURE =
      Pattern.compile("^  (?<key>how sure:) 0 of .*? so under (?<bound>[\\d.]+%) .*$");

  /** {@code why: https://…}, under the first {@code how sure:} line in a run. */
  private static final Pattern WHY = Pattern.compile("^ +(?<key>why:) (?<guide>\\S+)$");

  /** {@code the bound: if 2.95% of inputs …}: a fact of the long form under {@code how sure:}. */
  private static final Pattern EXPLAINED =
      Pattern.compile(
          "^    (?<key>the tries:|the runs:|the schedules:|the bound:|drawn this way:|edge cases:"
              + "|shrinking:) .*$");

  /**
   * {@code invariant "no balance goes below zero" broke after step 3: withdraw("alice", 1)}, or
   * {@code broke after the threads' steps}.
   */
  private static final Pattern INVARIANT =
      Pattern.compile(
          "^invariant (?<name>\".*\") (?<broke>broke)"
              + " (?:after step \\d+|after the threads' steps|at the start).*$");

  /** {@code step 3 failed: withdraw("alice", 1)}, {@code step 1 of thread 2 failed}, or threw. */
  private static final Pattern STEP_FAILED =
      Pattern.compile("^step \\d+(?: of thread \\d+)? (?<failed>failed|threw): .*$");

  /** {@code deadlock: thread 1 holds "London", waits for "NewYork"; thread 2 …}. */
  private static final Pattern DEADLOCK = Pattern.compile("^(?<deadlock>deadlock): .*$");

  /** {@code no order of the threads' steps, one at a time, gives what they saw}. */
  private static final Pattern NO_ORDER =
      Pattern.compile("^(?<noOrder>no order) of the threads' steps, .*$");

  /** {@code they saw: …}, {@code one at a time: …} and {@code the threads left: …}. */
  private static final Pattern ORDER_LINE =
      Pattern.compile("^  (?<key>they saw:|one at a time:|the threads left:) .*$");

  /** {@code thread 1 thread 2}: the interleaving's column headings. */
  private static final Pattern COLUMNS = Pattern.compile("^ *thread \\d+(?: +thread \\d+)*$");

  /** {@code thread 1}, one column's heading. */
  private static final Pattern COLUMN = Pattern.compile("thread \\d+");

  /** A lock's name as a line under a step shows it: {@code "London"}. */
  private static final String LOCK = "\"(?:[^\"\\\\]|\\\\.)*+\"";

  /**
   * {@code locks "London"}, {@code unlocks …}, {@code waits for …}, or a lock taken and let go,
   * {@code locks and unlocks "London"}, under a thread's step; or the same without the name.
   */
  private static final Pattern LOCK_EVENT =
      Pattern.compile(
          "^(?<indent> *)(?<event>locks and unlocks|locks|unlocks|waits for)(?: (?<lock>"
              + LOCK
              + "))?$");

  /** {@code allowed position = 80, …} and {@code did position = 80, …}. */
  private static final Pattern ALLOWED_OR_DID = Pattern.compile("^  (?<key>allowed|did) .*$");

  /**
   * {@code differs reserved 15 → 30 · status[B] rejected → approved}, or {@code changed …}: what
   * the code's state has that the spec's doesn't.
   */
  private static final Pattern DIFFERS =
      Pattern.compile("^  (?<key>differs|changed) (?<changes>.+)$");

  /** {@code status[B] rejected → approved}: one of them, the variable first. */
  private static final Pattern CHANGE = Pattern.compile("^(?<variable>\\S+)(?<values> .*)$");

  /** {@code keeps invariants Within, Accounted}. */
  private static final Pattern KEEPS =
      Pattern.compile("^  (?<keeps>keeps) {3}(?<word>invariants?) (?<names>.+)$");

  /** {@code breaks invariant Within: position <= Limit, with position = 110, Limit = 100}. */
  private static final Pattern BREAKS =
      Pattern.compile("^  (?<breaks>breaks) {2}(?<word>invariant) (?<name>\\w+)(?:: .*)?$");

  /** {@code invariants Within, Accounted not checked: set PROPTASTIC_TLC to …}. */
  private static final Pattern UNCHECKED =
      Pattern.compile("^  (?<key>invariants) (?<names>.+?) (?<unchecked>not checked): .*$");

  /** {@code ! most steps left the model: …}, or {@code ! flaky: …}. */
  private static final Pattern WARNING = Pattern.compile("^(?<warning>! .*)$");

  /**
   * {@code feeTest passed 100 tries · this draws 40 ways: .exhaustively() checks them all}: a pass
   * whose draws have no more ways to go than its tries, and the word that runs them all.
   */
  private static final Pattern EXHAUSTIBLE =
      Pattern.compile(
          "^(?<test>\\S+) (?<passed>passed) [\\d,]+ tr(?:y|ies) · (?<hint>this draws [\\d,]+ ways?:)"
              + " (?<word>\\.exhaustively\\(\\)) (?<rest>checks them all)$");

  /** {@code 2. reserve("B") ← position 80, …}: a shrunk step, and the state after the last. */
  private static final Pattern STEP =
      Pattern.compile("^(?<indent> *)(?<number>\\d+\\.) (?<step>.*?)(?<state> +← .*)?$");

  /** A shape, and how its groups are painted: each group's name, then its code. */
  private record Shape(Pattern pattern, List<String> paints) {
    Shape(Pattern pattern, String... groupsAndCodes) {
      this(pattern, List.of(groupsAndCodes));
    }
  }

  /** The lines that aren't facts, in the order they're tried. */
  private static final List<Shape> LINES =
      List.of(
          new Shape(HEADER, "test", BOLD, "failed", RED, "seed", CYAN),
          new Shape(VERDICT, "verdict", RED, "name", BOLD, "version", CYAN),
          new Shape(FOLLOWED, "followed", GREEN, "name", BOLD, "version", CYAN),
          new Shape(PASSED_ON_THREADS, "passed", GREEN, "threads", BOLD, "searched", BOLD),
          new Shape(HOW_SURE, "key", DIM, "bound", BOLD),
          new Shape(WHY, "key", DIM, "guide", CYAN),
          new Shape(EXPLAINED, "key", DIM),
          new Shape(INVARIANT, "name", BOLD, "broke", RED),
          new Shape(STEP_FAILED, "failed", RED),
          new Shape(DEADLOCK, "deadlock", RED),
          new Shape(NO_ORDER, "noOrder", RED),
          new Shape(ORDER_LINE, "key", DIM),
          new Shape(ALLOWED_OR_DID, "key", DIM),
          new Shape(KEEPS, "keeps", GREEN, "word", DIM, "names", BOLD),
          new Shape(BREAKS, "breaks", RED, "word", DIM, "name", BOLD),
          new Shape(UNCHECKED, "key", DIM, "names", BOLD, "unchecked", AMBER),
          new Shape(WARNING, "warning", AMBER),
          new Shape(
              EXHAUSTIBLE, "test", BOLD, "passed", GREEN, "hint", DIM, "word", CYAN, "rest", DIM));

  /** A line of any shape this knows, painted; any other as it is. */
  static String line(String line) {
    var differs = DIFFERS.matcher(line);
    if (differs.matches()) {
      return "  " + code(DIM, differs.group("key")) + " " + changes(differs.group("changes"));
    }
    for (var shape : LINES) {
      var matched = shape.pattern().matcher(line);
      if (matched.matches()) {
        return painted(matched, shape.paints().toArray(String[]::new));
      }
    }
    return line;
  }

  /** Each change, its variable amber: what to look at first. */
  private static String changes(String changes) {
    var out = new StringBuilder();
    for (var change : changes.split(" · ", -1)) {
      var parts = CHANGE.matcher(change);
      out.append(out.length() == 0 ? "" : " · ")
          .append(parts.matches() ? painted(parts, "variable", AMBER) : change);
    }
    return out.toString();
  }

  /**
   * A line under {@code shrunk steps:}: a step, its number dim, the step bold, the state dim; on
   * threads, the columns' headings bold, and a lock's event dim and its name bold.
   */
  static String step(String line) {
    var step = STEP.matcher(line);
    if (step.matches()) {
      return painted(step, "number", DIM, "step", BOLD, "state", DIM);
    }
    if (COLUMNS.matcher(line).matches()) {
      return COLUMN
          .matcher(line)
          .replaceAll(heading -> Matcher.quoteReplacement(code(BOLD, heading.group())));
    }
    var event = LOCK_EVENT.matcher(line);
    return event.matches() ? painted(event, "event", DIM, "lock", BOLD) : line;
  }
}
