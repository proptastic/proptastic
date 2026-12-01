package io.proptastic.core;

/**
 * A stateful test's failure: it carries what the run did, so the report lists the steps taken and
 * pins them, where a plain property shows its inputs.
 */
public sealed interface Traced permits InvariantBroken, NotAllowed, StepFailed {
  /** The steps taken up to the failure, the last the one that failed. */
  Trace trace();
}
