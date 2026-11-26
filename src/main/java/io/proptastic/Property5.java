package io.proptastic;

/**
 * A property over 5 draws, from {@code forAll}. Pin examples, then {@code .check}: examples run
 * first, don't count toward the tries and never shrink.
 */
public final class Property5<A, B, C, D, E> extends PropertyChain<Property5<A, B, C, D, E>> {
  Property5(Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d, Domain<E> e) {
    super(a, b, c, d, e);
  }

  /** One example, run before the random tries, its values in the draws' order. */
  public Property5<A, B, C, D, E> example(A a, B b, C c, D d, E e) {
    return add(a, b, c, d, e);
  }

  /** Runs the property now: throws with the shrunk counterexample if {@code check} fails. */
  @SuppressWarnings("unchecked")
  public void check(Check<A, B, C, D, E> check) {
    run(
        check,
        values ->
            check.check((A) values[0], (B) values[1], (C) values[2], (D) values[3], (E) values[4]));
  }

  /** The property's body. Serializable so a failure can name its inputs. */
  @FunctionalInterface
  public interface Check<A, B, C, D, E> extends java.io.Serializable {
    void check(A a, B b, C c, D d, E e) throws Throwable;
  }
}
