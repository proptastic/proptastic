package io.proptastic;

/// A property over 4 draws, from `forAll`. Pin examples, then `.check`: examples run first, don't
/// count toward the tries and never shrink.
///
/// ```java
/// forAll(strings(), strings(), strings(), strings())
///     .check((north, east, south, west) ->
///         assertEquals(north + east + south + west, String.join("", north, east, south, west)));
/// ```
public final class Property4<A, B, C, D> extends PropertyChain<Property4<A, B, C, D>> {
  Property4(Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d) {
    super(a, b, c, d);
  }

  /// One example, run before the random tries, its values in the draws' order.
  public Property4<A, B, C, D> example(A a, B b, C c, D d) {
    return add(a, b, c, d);
  }

  /// Runs the property now: throws with the shrunk counterexample if `check` fails.
  @SuppressWarnings("unchecked")
  public void check(Check<A, B, C, D> check) {
    run(check, values -> check.check((A) values[0], (B) values[1], (C) values[2], (D) values[3]));
  }

  /// The property's body. Serializable so a failure can name its inputs.
  @FunctionalInterface
  public interface Check<A, B, C, D> extends java.io.Serializable {
    /// Checks the four values drawn, in order; a failed assertion fails the property.
    void check(A a, B b, C c, D d) throws Throwable;
  }

  /// Runs the property against `model`: for each try, the code's `answer` must be the one the model
  /// allows, and every outcome the model names must come up, or be `.unreachable`. A pass prints
  /// what was followed.
  @SuppressWarnings("unchecked")
  public void follows(Model model, Answer<A, B, C, D> answer) {
    follow(
        model,
        answer,
        values -> answer.answer((A) values[0], (B) values[1], (C) values[2], (D) values[3]));
  }

  /// The code's answer to a try's values, for `.follows`. Serializable, as a check is.
  @FunctionalInterface
  public interface Answer<A, B, C, D> extends java.io.Serializable {
    /// The code's answer to the four values drawn, held to what the model allows.
    @org.jspecify.annotations.Nullable
    Object answer(A a, B b, C c, D d) throws Throwable;
  }
}
