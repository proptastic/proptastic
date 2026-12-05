package io.proptastic;

/**
 * What a step's argument is drawn from, in {@code .step(name, …, body)}: a {@link Domain}, or the
 * {@link Handles} earlier steps kept, {@code .step("deposit", accounts, amounts(), …)}. Nothing
 * else implements it.
 *
 * @param <S> the state a step is taken on, which a domain needn't see
 * @param <T> the argument's type
 */
public sealed interface Argument<S, T> permits Domain, Handles {}
