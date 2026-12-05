package io.proptastic.core;

import io.proptastic.Internal;
import java.util.Objects;

/**
 * A step that failed in its own body: an assertion in it, a postcondition of that one step ({@code
 * step 3 failed: withdraw("alice", 1)}), or anything else it threw ({@code step 3 threw: …}). It
 * stands for its cause, the step's own failure: the report leads with that failure's message, and
 * the bug is the cause's ({@link Bug}).
 */
@Internal
public final class StepFailed extends RuntimeException implements Traced {
  private static final long serialVersionUID = 1L;

  private final transient Trace trace;

  /** {@code cause}, thrown by the last of {@code trace}'s steps. */
  public StepFailed(Throwable cause, Trace trace) {
    super(line(cause, trace), cause);
    this.trace = trace;
  }

  @Override
  public Trace trace() {
    return trace;
  }

  /** The step's own failure. */
  public Throwable failure() {
    return Objects.requireNonNull(getCause());
  }

  /** {@code step 3 failed: withdraw("alice", 1)}: the line under the failure's own message. */
  public String line() {
    return Objects.requireNonNull(getMessage());
  }

  private static String line(Throwable cause, Trace trace) {
    var steps = trace.taken();
    return Plain.format(
        "step %d %s: %s",
        steps.size(),
        cause instanceof AssertionError ? "failed" : "threw",
        trace.said(steps.get(steps.size() - 1), Show.anywhere()));
  }
}
