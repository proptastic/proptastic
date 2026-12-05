package io.proptastic.core;

import io.proptastic.Internal;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * A step the spec doesn't allow from the state before it: {@code does not follow spec Reserve
 * sha256:1a2b3c4d (TLA+)}, then {@code step 2 is not one spec Reserve allows: reserve("B")}, with
 * what the spec allowed and what the code did. Keyed on the spec's name, as an invariant is on its
 * own, so a new version of the spec is the same bug.
 */
@Internal
public final class NotAllowed extends AssertionError implements Traced {
  private static final long serialVersionUID = 1L;

  private final String spec;
  private final String lead;
  private final transient Trace trace;
  private transient @Nullable Supplier<String> detail;
  private @Nullable String message;

  /**
   * The last of {@code trace}'s steps isn't one {@code spec} allows; {@code named} is the spec, its
   * version and kind, as the verdict names it, and {@code detail} says how. The detail is asked for
   * once, when the message is first read: shrinking makes many failures, and only the last is
   * shown.
   */
  public NotAllowed(String spec, String named, Supplier<String> detail, Trace trace) {
    super();
    this.spec = spec;
    this.lead = "does not follow " + named + "\n" + said(spec, trace) + "\n";
    this.detail = detail;
    this.trace = trace;
  }

  @Override
  public synchronized String getMessage() {
    if (message == null) {
      var said = detail == null ? "" : detail.get();
      message = lead + said;
      detail = null;
    }
    return message;
  }

  /** The spec's name. */
  public String spec() {
    return spec;
  }

  @Override
  public Trace trace() {
    return trace;
  }

  private static String said(String spec, Trace trace) {
    var steps = trace.taken();
    return Plain.format(
        "step %d is not one spec %s allows: %s",
        steps.size(), spec, trace.said(steps.get(steps.size() - 1), Show.anywhere()));
  }
}
