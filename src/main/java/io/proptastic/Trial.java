package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.Show;
import io.proptastic.core.TypedChoices;
import org.jspecify.annotations.Nullable;

/// What the explain phase runs a shrunk failure's property with, beyond decision 60's draws: tries
/// on choices it makes, a part or a draw drawn afresh and the rest held (decisions 192 and 193).
interface Trial {
  /// How a try went.
  enum Tried {
    /// A filter or an assumption rejected it, so it isn't counted.
    REJECTED,
    /// It passed, or failed as another bug.
    PASSED,
    /// It failed as the shrunk input did.
    FAILED
  }

  /// The property's values as `choices` draw them, without running the check; null if they can't be
  /// drawn, as a filter rejected them.
  Object @Nullable [] draw(Choices choices);

  /// The check run on what `choices` draw: how it went, and the choices drawn.
  Went run(Choices choices);

  /// How a try went, and the choices it drew, each draw's span kept where `choices` keep them.
  record Went(Tried tried, TypedChoices drawn) {}

  /// How the failure shows each value, and an event writes it.
  Show show();

  /// How many times a part or a draw is drawn afresh, `PROPTASTIC_REDRAWS`.
  int redraws();

  /// The fewest counted tries that can say anything: half of [#redraws], rounded up.
  default int fewest() {
    return (redraws() + 1) / 2;
  }
}
