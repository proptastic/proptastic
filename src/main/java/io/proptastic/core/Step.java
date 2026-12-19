package io.proptastic.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * One step of a stateful test's run: the step's name and the arguments drawn for it. A failure
 * prints it as a call, {@code withdraw("alice", 1)}, and pins it as {@code step("withdraw",
 * "alice", 1L)}, which {@code .example(…)} replays; or, for steps a step builder generated, as the
 * generated class's call, {@code withdraw("alice", 1L)}, which the compiler checks.
 *
 * @param name the step's name, as {@code .step(name, …)} gave it
 * @param arguments the values drawn for it, one per domain, in order
 * @param pins how the steps it's one of pin: by a generated class's calls, or by name
 * @param kept the handles the step kept, which it's printed as making: {@code var account1 =
 *     open()}
 */
public record Step(String name, List<Object> arguments, Pins pins, List<Handle> kept) {
  /** Copies the lists, so the step can't change once it's made. */
  public Step {
    arguments = Collections.unmodifiableList(new ArrayList<>(arguments));
    kept = List.copyOf(kept);
  }

  /** A step that keeps nothing, pinned as {@code pins} says. */
  public Step(String name, List<Object> arguments, Pins pins) {
    this(name, arguments, pins, List.of());
  }

  /** A step pinned by its name, {@code step("withdraw", "alice", 1L)}. */
  public Step(String name, List<Object> arguments) {
    this(name, arguments, Pins.BY_NAME);
  }

  /** This step, as one that kept {@code handles}. */
  public Step keeping(List<Handle> handles) {
    return new Step(name, arguments, pins, handles);
  }

  /** Whether a step builder generated a method that pins it: {@code deposit(account(1), 1L)}. */
  public boolean typed() {
    return pins.steps().contains(name);
  }

  /** Whether the pin names {@code handle} by a step builder's reference: {@code account(1)}. */
  public boolean referenced(Handle handle) {
    return pins.handles().contains(handle.name());
  }

  /**
   * The class whose static methods this step's pin calls, as a test imports them: the step
   * builder's generated class, when it pins the step or one of its handles; else none.
   */
  public Optional<String> imports() {
    boolean references =
        arguments.stream()
            .anyMatch(argument -> argument instanceof Handle handle && referenced(handle));
    return typed() || references ? Optional.of(pins.type()) : Optional.empty();
  }
}
