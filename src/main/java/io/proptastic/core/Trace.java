package io.proptastic.core;

import io.proptastic.Internal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What a stateful test's run did up to its failure: the steps it took, in order, the last of them
 * the one that failed, and the state after it, when the state says what it is. A step whose
 * precondition didn't hold was skipped, so it isn't here: the steps replay as listed.
 *
 * @param taken each step taken
 * @param state the state's own {@code toString} after the last step, when its class defines one
 * @param asItself whether each step is printed and pinned as its argument alone, a record step's
 *     record, rather than as its name and arguments
 */
@Internal
public record Trace(List<Step> taken, Optional<String> state, boolean asItself) implements Played {
  /** Copies {@code taken}, so the trace can't change once it's made. */
  public Trace {
    taken = List.copyOf(taken);
  }

  /** {@code withdraw("alice", 1)}, or a record step's record, as people read it. */
  public String said(Step step, Show show) {
    return show.value(shown(step));
  }

  /**
   * The steps numbered, a line each, the state after the last when it says what it is: what a
   * failure shows under {@code shrunk steps:}.
   */
  @Override
  public String steps(Show show) {
    var lines = new ArrayList<String>();
    for (int i = 0; i < taken.size(); i++) {
      lines.add((i + 1) + ". " + said(taken.get(i), show));
    }
    if (lines.isEmpty()) {
      return "(none: it failed at the start)";
    }
    if (state.isPresent()) {
      int last = lines.size() - 1;
      lines.set(last, lines.get(last) + "    ← " + state.get());
    }
    return String.join("\n", lines);
  }

  /**
   * The pin line that replays the steps, {@code .example(step("deposit", "alice", 1L), …)}, or a
   * record step's records, broken over lines past {@code width}; empty if an argument has no source
   * form.
   */
  @Override
  public Optional<String> pin(Show show, int width) {
    return show.example(taken.stream().map(this::shown).toArray(), width);
  }

  @Override
  public boolean byName() {
    return !asItself && taken.stream().anyMatch(step -> !step.typed());
  }

  @Override
  public Optional<String> imports() {
    return asItself
        ? Optional.empty()
        : taken.stream().flatMap(step -> step.imports().stream()).findFirst();
  }

  /** The step as it's printed and pinned: itself, or a record step's record. */
  private Object shown(Step step) {
    return asItself ? java.util.Objects.requireNonNull(step.arguments().get(0)) : step;
  }

  /**
   * {@code state}'s own {@code toString}, when its class defines one: {@link Object}'s says only
   * the class and a hash, which says nothing of what went wrong. What can't be seen is escaped.
   */
  public static Optional<String> stateOf(@Nullable Object state) {
    if (state == null) {
      return Optional.empty();
    }
    try {
      var defined = state.getClass().getMethod("toString").getDeclaringClass() != Object.class;
      return defined ? Optional.of(Show.visible(state.toString())) : Optional.empty();
    } catch (NoSuchMethodException e) {
      return Optional.empty();
    }
  }
}
