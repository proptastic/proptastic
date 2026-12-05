package io.proptastic.core;

import io.proptastic.Internal;

/**
 * An invariant that didn't hold after a step, or at the start: {@code invariant "no balance goes
 * below zero" broke after step 3: withdraw("alice", 1)}. It's the same bug as another failure only
 * if that one broke the same invariant, by name, so shrinking can't trade one broken invariant for
 * another ({@link Bug}).
 */
@Internal
public final class InvariantBroken extends AssertionError implements Traced {
  private static final long serialVersionUID = 1L;

  private final String invariant;
  private final transient Trace trace;

  /**
   * The failure for {@code invariant} not holding after the last of {@code trace}'s steps, or at
   * the start when it has none.
   */
  public InvariantBroken(String invariant, Trace trace) {
    super(said(invariant, trace));
    this.invariant = invariant;
    this.trace = trace;
  }

  /** The invariant's name, as {@code .invariant(name, …)} gave it. */
  public String invariant() {
    return invariant;
  }

  @Override
  public Trace trace() {
    return trace;
  }

  private static String said(String invariant, Trace trace) {
    var steps = trace.taken();
    if (steps.isEmpty()) {
      return Plain.format("invariant %s broke at the start", Show.quoted(invariant));
    }
    return Plain.format(
        "invariant %s broke after step %d: %s",
        Show.quoted(invariant),
        steps.size(),
        trace.said(steps.get(steps.size() - 1), Show.anywhere()));
  }
}
