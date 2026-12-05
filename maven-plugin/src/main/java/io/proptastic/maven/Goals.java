package io.proptastic.maven;

import java.util.List;
import java.util.Optional;

/**
 * The goals a build was asked for: which of proptastic's, and the phase it needs first, put in
 * before it, so {@code ./mvnw proptastic:run} compiles and runs the tests it answers of.
 */
final class Goals {
  private Goals() {}

  /** The lifecycle's phases from compiling the tests, in order. */
  private static final List<String> PHASES =
      List.of(
          "test-compile",
          "process-test-classes",
          "test",
          "prepare-package",
          "package",
          "pre-integration-test",
          "integration-test",
          "post-integration-test",
          "verify",
          "install",
          "deploy");

  private static final String PREFIX = "proptastic:";
  private static final String COORDINATES = "io.proptastic:proptastic-maven-plugin:";

  /** The goals that build models, which run as any plugin's goal does, not as a command. */
  private static final List<String> MODELS = List.of("tlc", "tlc-check", "tlc-fetch", "lake-build");

  /** Where proptastic's command goal is among {@code goals}; -1 when it isn't. */
  static int at(List<String> goals) {
    for (int index = 0; index < goals.size(); index++) {
      var goal = goals.get(index);
      boolean ours = goal.startsWith(PREFIX) || goal.startsWith(COORDINATES);
      if (ours && !MODELS.contains(goal.substring(goal.lastIndexOf(':') + 1))) {
        return index;
      }
    }
    return -1;
  }

  /** The command proptastic's goal names: {@code run} for {@code proptastic:run}. */
  static Optional<String> command(List<String> goals) {
    int at = at(goals);
    return at < 0
        ? Optional.empty()
        : Optional.of(goals.get(at).substring(goals.get(at).lastIndexOf(':') + 1));
  }

  /** The later of two phases, an empty one the earliest. */
  static String later(String one, String other) {
    return PHASES.indexOf(one) >= PHASES.indexOf(other) ? one : other;
  }

  /** {@code phase} put in before proptastic's goal, unless a goal before it reaches it already. */
  static void insert(List<String> goals, String phase) {
    int at = at(goals);
    if (at < 0 || phase.isEmpty()) {
      return;
    }
    boolean reached =
        goals.subList(0, at).stream()
            .anyMatch(goal -> PHASES.indexOf(goal) >= PHASES.indexOf(phase));
    if (!reached) {
      goals.add(at, phase);
    }
  }
}
