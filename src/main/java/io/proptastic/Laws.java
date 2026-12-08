package io.proptastic;

import io.proptastic.core.Show;
import java.util.List;

/**
 * What {@code checkOrdering} and {@code checkEquals} share: a contract's laws over three values
 * drawn from one domain, {@code a}, {@code b} and {@code c}. {@code b} is drawn again from {@code
 * a}'s choices one try in 4, and near it one in 4, and {@code c} from {@code b} the same way, so
 * equal values that aren't the same object, and nearly equal ones, meet often (decisions 150, 151,
 * 171 and 172).
 */
final class Laws {
  private Laws() {}

  /**
   * Three draws from {@code domain}, {@code a}, {@code b} and {@code c}: each later one maybe
   * again.
   */
  static <T> List<Domain<?>> draws(Domain<T> domain) {
    var first = new Again<>(domain, null);
    var second = new Again<>(domain, first);
    var third = new Again<>(domain, second);
    return List.of(first.named("a"), second.named("b"), third.named("c"));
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
