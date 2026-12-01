package io.proptastic.core;

/**
 * A step the spec doesn't allow from the state before it: {@code step 2 is not one spec Trading
 * allows: reserve("B")}, with what the spec allowed and what the code did. Keyed on the spec's
 * name, as an invariant is on its own.
 */
public final class NotAllowed extends AssertionError implements Traced {
  private static final long serialVersionUID = 1L;

  private final String spec;
  private final transient Trace trace;

  /** The last of {@code trace}'s steps isn't one {@code spec} allows; {@code detail} says how. */
  public NotAllowed(String spec, String detail, Trace trace) {
    super(said(spec, trace) + "\n" + detail);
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
