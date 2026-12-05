package io.proptastic.core;

import io.proptastic.Internal;
import org.jspecify.annotations.Nullable;

/**
 * Steps run on threads that went wrong: a deadlock, a thread stuck where proptastic can't see, an
 * invariant broken after the threads' steps, a step that failed on its thread, or answers that no
 * order of the steps, one at a time, gives. It carries the interleaving that did it.
 */
@Internal
public final class Interleaved extends AssertionError implements Traced {
  private static final long serialVersionUID = 1L;

  private final @Nullable String bug;
  private final transient Interleaving trace;

  /**
   * {@code message}, for what went wrong; {@code bug} keys it, so shrinking keeps a deadlock a
   * deadlock: {@code "deadlock"}, {@code "no order"}, an invariant's name.
   */
  public Interleaved(String message, String bug, Interleaving trace) {
    super(message);
    this.bug = bug;
    this.trace = trace;
  }

  /**
   * A step's own failure on its thread, {@code cause}: its message, then the line naming the step
   * and thread. The bug is the cause's.
   */
  public Interleaved(String line, Throwable cause, Interleaving trace) {
    super(lead(cause) + line, cause);
    this.bug = null;
    this.trace = trace;
  }

  /** What keys the bug, or none when it's the cause's. */
  public @Nullable String bug() {
    return bug;
  }

  @Override
  public Interleaving trace() {
    return trace;
  }

  private static String lead(Throwable cause) {
    var said = cause.getMessage();
    if (cause instanceof AssertionError) {
      return said == null || said.isBlank() ? "" : said.strip() + "\n";
    }
    return cause.getClass().getSimpleName() + (said == null ? "" : ": " + said.strip()) + "\n";
  }
}
