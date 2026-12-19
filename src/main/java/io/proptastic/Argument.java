package io.proptastic;

/// What a step's argument is drawn from, in `.step(name, …, body)`: a [Domain]; the [Handles]
/// earlier steps kept, `.step("deposit", accounts, amounts(), …)`; or a domain the state gives,
/// `fromState(account -> longs().atLeast(1).atMost(account.balance()))`. Nothing else implements
/// it.
///
/// @param <S> the state a step is taken on, which only `fromState` sees
/// @param <T> the argument's type
public sealed interface Argument<S, T> permits Domain, Handles, FromState {}
