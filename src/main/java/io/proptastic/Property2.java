package io.proptastic;

/// A property over 2 draws, from `forAll`. Pin examples, then `.check`: examples run first, don't
/// count toward the tries and never shrink.
///
/// ```java
/// forAll(integers(), integers())
///     .example(0, 0)
///     .check((left, right) -> assertEquals(left + right, right + left));
/// ```
public final class Property2<A, B> extends PropertyChain<Property2<A, B>> {
  Property2(Domain<A> a, Domain<B> b) {
    super(a, b);
  }

  /// One example, run before the random tries, its values in the draws' order.
  public Property2<A, B> example(A a, B b) {
    return add(a, b);
  }

  /// Runs the property now: throws with the shrunk counterexample if `check` fails.
  @SuppressWarnings("unchecked")
  public void check(Check<A, B> check) {
    run(check, values -> check.check((A) values[0], (B) values[1]));
  }

  /// The property's body. Serializable so a failure can name its inputs.
  @FunctionalInterface
  public interface Check<A, B> extends java.io.Serializable {
    /// Checks the two values drawn, in order; a failed assertion fails the property.
    void check(A a, B b) throws Throwable;
  }

  /// Runs the property against `model`: for each try, the code's `answer` must be the one the model
  /// allows, and every outcome the model names must come up, or be `.unreachable`. A pass prints
  /// what was followed.
  @SuppressWarnings("unchecked")
  public void follows(Model model, Answer<A, B> answer) {
    follow(model, answer, values -> answer.answer((A) values[0], (B) values[1]));
  }

  /// The code's answer to a try's values, for `.follows`. Serializable, as a check is.
  @FunctionalInterface
  public interface Answer<A, B> extends java.io.Serializable {
    /// The code's answer to the two values drawn, held to what the model allows.
    @org.jspecify.annotations.Nullable
    Object answer(A a, B b) throws Throwable;
  }
}
