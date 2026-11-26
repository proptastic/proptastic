package io.proptastic;

/**
 * A property over 4 draws, from {@code forAll}. Pin examples, then {@code .check}: examples run
 * first, don't count toward the tries and never shrink.
 */
public final class Property4<A, B, C, D> extends PropertyChain<Property4<A, B, C, D>> {
  Property4(Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d) {
    super(a, b, c, d);
  }

  /** One example, run before the random tries, its values in the draws' order. */
  public Property4<A, B, C, D> example(A a, B b, C c, D d) {
    return add(a, b, c, d);
  }

  /** Runs the property now: throws with the shrunk counterexample if {@code check} fails. */
  @SuppressWarnings("unchecked")
  public void check(Check<A, B, C, D> check) {
    run(check, values -> check.check((A) values[0], (B) values[1], (C) values[2], (D) values[3]));
  }

  /** The property's body. Serializable so a failure can name its inputs. */
  @FunctionalInterface
  public interface Check<A, B, C, D> extends java.io.Serializable {
    void check(A a, B b, C c, D d) throws Throwable;
  }
}
