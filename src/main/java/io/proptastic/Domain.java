package io.proptastic;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Where a property's inputs come from: "for all x in the domain". A domain draws a value from a
 * choice sequence and from nothing else, so a saved sequence replays a try exactly and a smaller
 * sequence draws a simpler value.
 *
 * <p>Make your own by combining domains, {@code domain(symbols(), quantities(), sides(),
 * Trade::new)}; by naming each draw, {@code domain(source -> new Trade(source.draw(symbols()),
 * …))}; or from one with {@link #map}, {@link #filter} and {@link #flatMap}.
 */
public abstract class Domain<T> {
  Domain() {}

  /** One value, from the try's choices. */
  abstract T drawFrom(Source d);

  /**
   * The domain's structure, for its fingerprint: the factories, their bounds and sizes, and how
   * they nest, {@code lists(strings[0,100])[0,100]}. A function given to {@link #map} or a
   * constructor given to {@code domain(…)} shows only as its place, never its code, so editing one
   * keeps the fingerprint.
   */
  abstract String shape();

  /** A domain from a body that draws, with its {@code shape}; proptastic's own, never a user's. */
  static <T> Domain<T> of(String shape, Body<T> body) {
    return new Domain<>() {
      @Override
      T drawFrom(Source d) {
        return body.draw(d);
      }

      @Override
      String shape() {
        return shape;
      }
    };
  }

  @FunctionalInterface
  interface Body<T> {
    T draw(Source d);
  }

  /** Each value passed through {@code f}. */
  public final <R> Domain<R> map(Function<? super T, ? extends R> f) {
    Objects.requireNonNull(f);
    return of("map(" + shape() + ")", source -> f.apply(drawFrom(source)));
  }

  /**
   * Only the values that pass {@code keep}. A try that can't find one within 100 draws is
   * discarded, as an assumption would discard it.
   */
  public final Domain<T> filter(Predicate<? super T> keep) {
    Objects.requireNonNull(keep);
    return of(
        "filter(" + shape() + ")",
        source -> {
          for (int i = 0; i < Source.FILTER_ATTEMPTS; i++) {
            T value = drawFrom(source);
            if (keep.test(value)) {
              return value;
            }
          }
          throw new Source.Rejected(
              "a filter", "a filter rejected " + Source.FILTER_ATTEMPTS + " values in a row");
        });
  }

  /**
   * A value from the domain that this one's value picks, for when one value decides another's
   * domain: {@code integers().atLeast(0).atMost(9).flatMap(n -> lists(strings()).ofSize(n))}.
   */
  public final <R> Domain<R> flatMap(Function<? super T, ? extends Domain<? extends R>> f) {
    Objects.requireNonNull(f);
    return of("flatMap(" + shape() + ")", source -> source.draw(f.apply(drawFrom(source))));
  }
}
