package io.proptastic;

/// A property over 6 draws, from `forAll`. Pin examples, then `.check`: examples run first, don't
/// count toward the tries and never shrink.
///
/// ```java
/// forAll(integers(), integers(), integers(), integers(), integers(), integers())
///     .check((one, two, three, four, five, six) ->
///         assertEquals(6, List.of(one, two, three, four, five, six).size()));
/// ```
public final class Property6<A, B, C, D, E, F> extends PropertyChain<Property6<A, B, C, D, E, F>> {
  Property6(Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d, Domain<E> e, Domain<F> f) {
    super(a, b, c, d, e, f);
  }

  /// One example, run before the random tries, its values in the draws' order.
  public Property6<A, B, C, D, E, F> example(A a, B b, C c, D d, E e, F f) {
    return add(a, b, c, d, e, f);
  }

  /// Runs the property now: throws with the shrunk counterexample if `check` fails.
  @SuppressWarnings("unchecked")
  public void check(Check<A, B, C, D, E, F> check) {
    run(
        check,
        values ->
            check.check(
                (A) values[0],
                (B) values[1],
                (C) values[2],
                (D) values[3],
                (E) values[4],
                (F) values[5]));
  }

  /// The property's body. Serializable so a failure can name its inputs.
  @FunctionalInterface
  public interface Check<A, B, C, D, E, F> extends java.io.Serializable {
    /// Checks the six values drawn, in order; a failed assertion fails the property.
    void check(A a, B b, C c, D d, E e, F f) throws Throwable;
  }

  /// Runs the property against `model`: for each try, the code's `answer` must be the one the model
  /// allows, and every outcome the model names must come up, or be `.unreachable`. A pass prints
  /// what was followed.
  @SuppressWarnings("unchecked")
  public void follows(Model model, Answer<A, B, C, D, E, F> answer) {
    follow(
        model,
        answer,
        values ->
            answer.answer(
                (A) values[0],
                (B) values[1],
                (C) values[2],
                (D) values[3],
                (E) values[4],
                (F) values[5]));
  }

  /// The code's answer to a try's values, for `.follows`. Serializable, as a check is.
  @FunctionalInterface
  public interface Answer<A, B, C, D, E, F> extends java.io.Serializable {
    /// The code's answer to the six values drawn, held to what the model allows.
    @org.jspecify.annotations.Nullable
    Object answer(A a, B b, C c, D d, E e, F f) throws Throwable;
  }
}
