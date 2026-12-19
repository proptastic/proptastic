package io.proptastic;

/// A property over 3 draws, from `forAll`. Pin examples, then `.check`: examples run first, don't
/// count toward the tries and never shrink.
///
/// ```java
/// forAll(integers(), integers(), integers())
///     .example(0, 0, 0)
///     .check((first, second, third) -> assertEquals(
///         Math.max(first, Math.max(second, third)), Math.max(Math.max(first, second), third)));
/// ```
public final class Property3<A, B, C> extends PropertyChain<Property3<A, B, C>> {
  Property3(Domain<A> a, Domain<B> b, Domain<C> c) {
    super(a, b, c);
  }

  /// One example, run before the random tries, its values in the draws' order.
  public Property3<A, B, C> example(A a, B b, C c) {
    return add(a, b, c);
  }

  /// Runs the property now: throws with the shrunk counterexample if `check` fails.
  @SuppressWarnings("unchecked")
  public void check(Check<A, B, C> check) {
    run(check, values -> check.check((A) values[0], (B) values[1], (C) values[2]));
  }

  /// The property's body. Serializable so a failure can name its inputs.
  @FunctionalInterface
  public interface Check<A, B, C> extends java.io.Serializable {
    /// Checks the three values drawn, in order; a failed assertion fails the property.
    void check(A a, B b, C c) throws Throwable;
  }

  /// Runs the property against `model`: for each try, the code's `answer` must be the one the model
  /// allows, and every outcome the model names must come up, or be `.unreachable`. A pass prints
  /// what was followed.
  @SuppressWarnings("unchecked")
  public void follows(Model model, Answer<A, B, C> answer) {
    follow(model, answer, values -> answer.answer((A) values[0], (B) values[1], (C) values[2]));
  }

  /// The code's answer to a try's values, for `.follows`. Serializable, as a check is.
  @FunctionalInterface
  public interface Answer<A, B, C> extends java.io.Serializable {
    /// The code's answer to the three values drawn, held to what the model allows.
    @org.jspecify.annotations.Nullable
    Object answer(A a, B b, C c) throws Throwable;
  }
}
