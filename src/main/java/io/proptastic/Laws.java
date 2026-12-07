package io.proptastic;

import io.proptastic.core.Show;
import java.util.Comparator;

/**
 * A property whose check is a contract's laws over three drawn values, {@code a}, {@code b} and
 * {@code c}: {@code orderLaws(versions(), Version.ORDER).check()} or {@code
 * equalityLaws(any(Order.class)).check()}. It's started as {@code forAll} starts one, so {@code
 * .tries}, {@code .seed}, {@code .id} and {@code .example} work on it. {@code b} is drawn again
 * from {@code a}'s choices one try in 4, and {@code c} from {@code b}'s, so equal values that
 * aren't the same object meet often (decisions 150 and 151).
 */
public final class Laws<T> extends PropertyChain<Laws<T>> {
  /** The laws, checked on each try's three values. */
  private final Check<T> laws;

  private Laws(Domain<T> first, Domain<T> second, Domain<T> third, Check<T> laws) {
    super(first, second, third);
    this.laws = laws;
  }

  /** {@code laws} over three draws from {@code domain}, each after the first maybe drawn again. */
  private static <T> Laws<T> of(Domain<T> domain, Check<T> laws) {
    var first = new Again<>(domain, null);
    var second = new Again<>(domain, first);
    var third = new Again<>(domain, second);
    return new Laws<>(first.named("a"), second.named("b"), third.named("c"), laws);
  }

  /** A comparator's laws over {@code domain}'s values: see {@link Proptastic#orderLaws}. */
  static <T> Laws<T> order(Domain<T> domain, Comparator<? super T> comparator) {
    return of(domain, new OrderLaws<T>(comparator)::check);
  }

  /** Equality's laws over {@code domain}'s values: see {@link Proptastic#equalityLaws}. */
  static <T> Laws<T> equality(Domain<T> domain) {
    return of(domain, EqualityLaws::check);
  }

  /** One example, run before the random tries: {@code a}, {@code b} and {@code c}. */
  public Laws<T> example(T a, T b, T c) {
    return add(a, b, c);
  }

  /** Runs the property now: throws with the shrunk counterexample if a law fails. */
  @SuppressWarnings("unchecked")
  public void check() {
    run(laws, values -> laws.check((T) values[0], (T) values[1], (T) values[2]));
  }

  /** The laws over three values. Serializable so a failure can name them {@code a, b, c}. */
  @FunctionalInterface
  interface Check<T> extends java.io.Serializable {
    void check(T a, T b, T c) throws Throwable;
  }

  /** A law that failed: its name, then what broke it. */
  static AssertionError broken(String law, String what) {
    return new AssertionError(law + ": " + what);
  }

  /** A law that failed as {@code cause} was thrown. */
  static AssertionError broken(String law, String what, Throwable cause) {
    return new AssertionError(law + ": " + what, cause);
  }

  /** {@code value} as a counterexample shows it. */
  static String shown(Object value) {
    return Show.of(value);
  }
}
