package io.proptastic;

/**
 * What a step's argument is drawn from, in {@code .step(name, …, body)}: a {@link Domain}; the
 * {@link Handles} earlier steps kept, {@code .step("deposit", accounts, amounts(), …)}; or a domain
 * the state gives, {@code fromState(account -> longs().atLeast(1).atMost(account.balance()))}.
 * Nothing else implements it.
 *
 * @param <S> the state a step is taken on, which only {@code fromState} sees
 * @param <T> the argument's type
 */
public sealed interface Argument<S, T> permits Domain, Handles, FromState {}
