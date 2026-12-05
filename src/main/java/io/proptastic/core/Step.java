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
 * @param kept the handles the step kept, which it's printed as making: {@code var account1 =
 *     open()}
 */
public record Step(String name, List<Object> arguments, String pins, List<Handle> kept) {
  public Step {
    arguments = Collections.unmodifiableList(new ArrayList<>(arguments));
    kept = List.copyOf(kept);
  }

  /** A step that keeps nothing, pinned by {@code pins}' static methods. */
  public Step(String name, List<Object> arguments, String pins) {
    this(name, arguments, pins, List.of());
  }

  /** A step pinned by its name, {@code step("withdraw", "alice", 1L)}. */
  public Step(String name, List<Object> arguments) {
    this(name, arguments, "");
  }

  /** This step, as one that kept {@code handles}. */
  public Step keeping(List<Handle> handles) {
    return new Step(name, arguments, pins, handles);
  }

  /** Whether an argument is a handle, which a step builder's typed pin can't take. */
  public boolean drawsHandles() {
    return arguments.stream().anyMatch(Handle.class::isInstance);
  }
}
