package io.proptastic.core;

import io.proptastic.Internal;

/**
 * A stateful test's failure: it carries what the run did, so the report lists the steps taken and
 * pins them, where a plain property shows its inputs.
 */
@Internal
public sealed interface Traced permits InvariantBroken, Interleaved, NotAllowed, StepFailed {
  /**
   * What the run did up to the failure: the steps taken, the last the one that failed; or, on
   * threads, each thread's steps as they interleaved.
   */
  Played trace();
}
