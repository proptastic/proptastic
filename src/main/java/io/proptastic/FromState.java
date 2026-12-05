package io.proptastic;

import java.util.function.Function;

/**
 * A step's argument drawn from a domain the state gives, as the run reaches the step: {@code
 * fromState(account -> longs().atLeast(1).atMost(account.balance()))}.
 *
 * @param domain the domain to draw from, given the state as it is before the step
 */
record FromState<S, T>(Function<S, Domain<T>> domain) implements Argument<S, T> {
  /** The domain {@code state} gives. */
  Domain<T> on(S state) {
    return domain.apply(state);
  }
}
