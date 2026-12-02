package io.proptastic.core;

import static io.proptastic.core.Colour.AMBER;
import static io.proptastic.core.Colour.BOLD;
import static io.proptastic.core.Colour.CYAN;
import static io.proptastic.core.Colour.DIM;
import static io.proptastic.core.Colour.GREEN;
import static io.proptastic.core.Colour.RED;
import static io.proptastic.core.Colour.painted;

import java.util.List;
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
          "^(?<indent> {2,})(?<key>shrunk counterexample|counterexample|pin it|rerun|shrunk steps"
              + "|saved|failed at):(?<value>.*)$");

  /** A value and the comment after it: {@code order = new Order(0, 1, 1) // Order(…)}. */
  static final Pattern COMMENT = Pattern.compile("^(?<value>.*?)(?<comment>  // .*)$");

  /** {@code sortKeepsSize failed after 2 tries (seed 0x1ba2e4772f7cf8cc)}. */
  private static final Pattern HEADER =
      Pattern.compile(
          "^(?<test>\\S.*?) (?<failed>failed) (?:after [\\d,]+ tr(?:y|ies)|on example .+?)"
              + " \\(seed (?<seed>0x[0-9a-f]+)\\)$");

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

  /** {@code how sure: 0 of 100 tries failed, so under 3% of inputs drawn this way fail it …}. */
  private static final Pattern HOW_SURE =
      Pattern.compile("^  (?<key>how sure:) 0 of .*? so under (?<bound>[\\d.]+%) .*$");

  /** {@code invariant "no balance goes below zero" broke after step 3: withdraw("alice", 1)}. */
  private static final Pattern INVARIANT =
      Pattern.compile(
          "^invariant (?<name>\".*\") (?<broke>broke) (?:after step \\d+|at the start).*$");

  /** {@code step 3 failed: withdraw("alice", 1)}, or {@code threw}. */
  private static final Pattern STEP_FAILED =
      Pattern.compile("^step \\d+ (?<failed>failed|threw): .*$");

  /** {@code allowed position = 80, …} and {@code did position = 80, …}. */
  private static final Pattern ALLOWED_OR_DID = Pattern.compile("^  (?<key>allowed|did) .*$");

  /** {@code ! most steps left the model: …}, or {@code ! flaky: …}. */
  private static final Pattern WARNING = Pattern.compile("^(?<warning>! .*)$");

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
          new Shape(HOW_SURE, "key", DIM, "bound", BOLD),
          new Shape(INVARIANT, "name", BOLD, "broke", RED),
          new Shape(STEP_FAILED, "failed", RED),
          new Shape(ALLOWED_OR_DID, "key", DIM),
          new Shape(WARNING, "warning", AMBER));

  /** A line of any shape this knows, painted; any other as it is. */
  static String line(String line) {
    for (var shape : LINES) {
      var matched = shape.pattern().matcher(line);
      if (matched.matches()) {
        return painted(matched, shape.paints().toArray(String[]::new));
      }
    }
    return line;
  }

  /** A shrunk step under {@code shrunk steps:}: its number dim, the step bold, the state dim. */
  static String step(String line) {
    var step = STEP.matcher(line);
    return step.matches() ? painted(step, "number", DIM, "step", BOLD, "state", DIM) : line;
  }
}
