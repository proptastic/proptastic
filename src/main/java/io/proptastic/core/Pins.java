package io.proptastic.core;

import io.proptastic.Internal;
import java.util.Set;

/**
 * How a step builder's generated class pins steps: as calls to its static methods, {@code
 * deposit(account(1), 1L)}, which a test imports, {@code import static bank.BankingStep.*}. A step
 * it has no method for pins by name, {@code step("close", account(1))}, still naming a handle by
 * the class's reference when it has one.
 *
 * @param type the generated class, as source names it from anywhere, {@code bank.BankingStep};
 *     empty for steps pinned by name
 * @param steps the steps it has a method for
 * @param handles the names of the handles it has a reference for, {@code account(int)}
 */
@Internal
public record Pins(String type, Set<String> steps, Set<String> handles) {
  /** Steps no step builder generated: each pinned by name, each handle as {@code handle(…)}. */
  public static final Pins BY_NAME = new Pins("", Set.of(), Set.of());

  /** Copies the sets, so the pins can't change once they're made. */
  public Pins {
    steps = Set.copyOf(steps);
    handles = Set.copyOf(handles);
  }
}
