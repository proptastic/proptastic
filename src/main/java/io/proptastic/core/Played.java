package io.proptastic.core;

import java.util.Optional;

/**
 * What a stateful test's run did, as its failure shows it: the steps under {@code shrunk steps:},
 * and the pin line that replays them.
 */
public sealed interface Played permits Trace, Interleaving {
  /** The steps, a line each: what a failure shows under {@code shrunk steps:}. */
  String steps(Show show);

  /** The pin line that replays the steps, broken past {@code width}; empty without source form. */
  Optional<String> pin(Show show, int width);
}
