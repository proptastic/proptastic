package io.proptastic;

/**
 * A property over 3 draws, from {@code forAll}. Pin examples, then {@code .check}: examples run
 * first, don't count toward the tries and never shrink.
 */
public final class Property3<A, B, C> extends PropertyChain<Property3<A, B, C>> {
  Property3(Domain<A> a, Domain<B> b, Domain<C> c) {
    super(a, b, c);
  }

  /** One example, run before the random tries, its values in the draws' order. */
  public Property3<A, B, C> example(A a, B b, C c) {
    return add(a, b, c);
  }

  /** Runs the property now: throws with the shrunk counterexample if {@code check} fails. */
  @SuppressWarnings("unchecked")
  public void check(Check<A, B, C> check) {
    run(check, values -> check.check((A) values[0], (B) values[1], (C) values[2]));
  }

  /** The property's body. Serializable so a failure can name its inputs. */
  @FunctionalInterface
  public interface Check<A, B, C> extends java.io.Serializable {
    void check(A a, B b, C c) throws Throwable;
  }
}
