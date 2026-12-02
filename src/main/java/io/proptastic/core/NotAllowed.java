package io.proptastic.core;

/**
 * A step the spec doesn't allow from the state before it: {@code does not follow spec Reserve
 * sha256:1a2b3c4d (TLA+)}, then {@code step 2 is not one spec Reserve allows: reserve("B")}, with
 * what the spec allowed and what the code did. Keyed on the spec's name, as an invariant is on its
 * own, so a new version of the spec is the same bug.
 */
public final class NotAllowed extends AssertionError implements Traced {
  private static final long serialVersionUID = 1L;

  private final String spec;
  private final transient Trace trace;

  /**
   * The last of {@code trace}'s steps isn't one {@code spec} allows; {@code named} is the spec, its
   * version and kind, as the verdict names it, and {@code detail} says how.
   */
  public NotAllowed(String spec, String named, String detail, Trace trace) {
    super("does not follow " + named + "\n" + said(spec, trace) + "\n" + detail);
    this.spec = spec;
    this.trace = trace;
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
    return "step %d is not one spec %s allows: %s"
        .formatted(steps.size(), spec, trace.said(steps.get(steps.size() - 1), Show.anywhere()));
  }
}
