package io.proptastic.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One step of a stateful test's run: the step's name and the arguments drawn for it. A failure
 * prints it as a call, {@code withdraw("alice", 1)}, and pins it as {@code step("withdraw",
 * "alice", 1L)}, which {@code .example(…)} replays; or, for steps a step builder generated, as the
 * generated class's call, {@code BankingStep.withdraw("alice", 1L)}, which the compiler checks.
 *
 * @param name the step's name, as {@code .step(name, …)} gave it
 * @param arguments the values drawn for it, one per domain, in order
 * @param pins the class whose static methods pin it, {@code BankingStep}, or empty for {@code
 *     step(…)}
 */
public record Step(String name, List<Object> arguments, String pins) {
  public Step {
    arguments = Collections.unmodifiableList(new ArrayList<>(arguments));
  }

  /** A step pinned by its name, {@code step("withdraw", "alice", 1L)}. */
  public Step(String name, List<Object> arguments) {
    this(name, arguments, "");
  }
}
