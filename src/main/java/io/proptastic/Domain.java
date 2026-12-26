package io.proptastic;

import io.proptastic.core.Spans;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/// Where a property's inputs come from: "for all x in the domain". A domain draws a value from a
/// choice sequence and from nothing else, so a saved sequence replays a try exactly and a smaller
/// sequence draws a simpler value.
///
/// Make your own by combining domains, `domain(symbols(), quantities(), sides(), Trade::new)`; by
/// naming each draw, `domain(source -> new Trade(source.draw(symbols()), …))`; or from one with
/// [#map], [#filter] and [#flatMap].
public abstract non-sealed class Domain<T> implements Argument<Object, T> {
  Domain() {}

  /// One value, from the try's choices.
  abstract T drawFrom(Source d);

  /// The choices this domain's plain path, edges aside, draws `value` from, so an edge it drew is
  /// ordered by its value and shrinking can leave it (decision 80); null where the domain can't
  /// say, or the plain path never draws it.
  long @Nullable [] plainChoices(T value) {
    return null;
  }

  /// A value near `value`, which this domain just drew, that `hint` picks: this domain's own
  /// neighbour, for a law's near draw (decision 171); null where it has none. A leaf domain that
  /// knows one overrides it and passes what it drew through [Source#near]. A domain made from
  /// others, by [#map], [#flatMap], [#filter], a record or `oneOf`, needs nothing: its leaves draw
  /// from the same source, which hands them the hint.
  @Nullable T neighbour(T value, long hint) {
    return null;
  }

  /// `value`, an edge drawn from `mark` on, said to the choices as the value the plain path draws:
  /// see [#plainChoices].
  final T edge(Source source, int mark, T value) {
    source.plainly(mark, this, value, plainChoices(value));
    return value;
  }

  /// `first`, then `rest`: a draw's choices after another's.
  static long[] then(long[] first, long... rest) {
    var out = java.util.Arrays.copyOf(first, first.length + rest.length);
    System.arraycopy(rest, 0, out, first.length, rest.length);
    return out;
  }

  /// The domain's structure, for its fingerprint: the factories, their bounds and sizes, and how
  /// they nest, `lists(strings[0,100])[0,100]`. A function given to [#map] or a constructor given
  /// to `domain(…)` shows only as its place, never its code, so editing one keeps the fingerprint.
  abstract String shape();

  /// How many cases it picks between, as steps given as values count them for their tries (decision
  /// 185): a sealed type's subtypes, an enum's constants, a `oneOf`'s parts' added up, and
  /// otherwise one.
  int cases() {
    return 1;
  }

  /// A domain from a body that draws, with its `shape`; proptastic's own, never a user's.
  static <T> Domain<T> of(String shape, Body<T> body) {
    return of(shape, 1, body);
  }

  /// A domain of `cases` cases, as [#cases] counts them.
  static <T> Domain<T> of(String shape, int cases, Body<T> body) {
    return new Domain<>() {
      @Override
      T drawFrom(Source d) {
        return body.draw(d);
      }

      @Override
      String shape() {
        return shape;
      }

      @Override
      int cases() {
        return cases;
      }
    };
  }

  /// A domain whose value is made from several draws, each a field, with its `shape`: the whole
  /// drawn in a record's span (decision 108).
  static <T> Domain<T> record(String shape, Body<T> body) {
    return of(
        shape,
        source -> {
          int span = source.open(Spans.Label.RECORD);
          T value = body.draw(source);
          source.close(span);
          return value;
        });
  }

  @FunctionalInterface
  interface Body<T> {
    T draw(Source d);
  }

  /// This domain, with `values` drawn often as well, one try in 8: edge values of your own, such as
  /// `integers().atLeast(1).atMost(3000).edges(1900, 2000, 2100)` for a leap-year rule. The rest of
  /// the tries draw from this domain as before. A counterexample found at an edge value shrinks
  /// among the edges, toward the first given, then, where this domain draws that value too, to the
  /// smallest value that fails, edge or not.
  ///
  /// ```java
  /// forAll(integers().atLeast(1).atMost(3000).edges(1900, 2000, 2100))
  ///     .check(year -> assertEquals(Year.isLeap(year), Year.of(year).isLeap()));
  /// ```
  @SafeVarargs
  public final Domain<T> edges(T... values) {
    // Read one by one, as Proptastic.elements(T...) does.
    List<T> each = new ArrayList<>(values.length);
    for (T value : values) {
      each.add(value);
    }
    return edges(each);
  }

  /// This domain, with `values` drawn often as well: see [#edges(Object\[\])].
  public final Domain<T> edges(Collection<? extends T> values) {
    return new EdgesOfYourOwn<>(this, Proptastic.elements(values));
  }

  /// How often a domain's own edge values are drawn: one try in this many.
  static final int EDGES_ONE_IN = 8;

  /// Each value passed through `f`.
  ///
  /// ```java
  /// forAll(integers().atLeast(0).atMost(1000).map(half -> half * 2))
  ///     .check(even -> assertEquals(0, even % 2));
  /// ```
  public final <R> Domain<R> map(Function<? super T, ? extends R> f) {
    Objects.requireNonNull(f);
    return of("map(" + shape() + ")", source -> f.apply(drawFrom(source)));
  }

  /// This domain, its values written as Java source as `form` says, for a type proptastic can't
  /// write itself: `money().writtenAs(amount -> "Money.parse(\"" + amount + "\")")`, so a failure's
  /// pin line reads `.example(Money.parse("USD 0.01"))` rather than pinning the seed. The text goes
  /// into the pin line as it is, so make it compile where the test is. A value keeps its form
  /// wherever it ends up, in a list, a record or a value [#map] returns unchanged; a value `map`
  /// makes anew has none, unless that domain says how to write it too. It draws as this domain
  /// does, so no seed or corpus entry changes, and `form` is called only when a pin line is
  /// written. A `form` that throws leaves the value with no source form.
  ///
  /// ```java
  /// forAll(elements("en-GB", "tr-TR")
  ///         .map(Locale::forLanguageTag)
  ///         .writtenAs(locale -> "Locale.forLanguageTag(\"" + locale.toLanguageTag() + "\")"))
  ///     .check(locale -> assertEquals(locale, Locale.forLanguageTag(locale.toLanguageTag())));
  /// ```
  public final Domain<T> writtenAs(Function<? super T, String> form) {
    Objects.requireNonNull(form);
    return new WrittenAs<>(this, form);
  }

  /// This domain, its draw named `label` where a failure shows it: the counterexample line, `low =
  /// 1`; `fails for any`; the sizes table; and the block comment before its value in the pin line.
  /// A label is for output only: the pin passes values by place, so it needn't be a Java name, and
  /// it wins over the name javac kept for the check's parameter, or names a draw where javac kept
  /// none. Say it last, as a domain made from this one, by [#map] or [#filter], has no name. It
  /// draws as this domain does, so no seed or corpus entry changes. Refused if it's empty, holds
  /// the two characters that end a block comment or a line break, or holds a backslash and a `u`, a
  /// Unicode escape javac reads even in a comment.
  ///
  /// ```java
  /// forAll(integers().named("low"), integers().named("high"))
  ///     .check((low, high) -> assertEquals(Math.max(low, high), Math.max(high, low)));
  /// ```
  public final Domain<T> named(String label) {
    Objects.requireNonNull(label);
    return Named.of(this, label);
  }

  /// Only the values that pass `keep`. A try that can't find one within 100 draws is discarded, as
  /// an assumption would discard it.
  ///
  /// ```java
  /// forAll(integers().filter(number -> number % 2 == 0)).check(even -> assertEquals(0, even % 2));
  /// ```
  public final Domain<T> filter(Predicate<? super T> keep) {
    Objects.requireNonNull(keep);
    return kept("filter(" + shape() + ")", "a filter", keep);
  }

  /// This domain without `values`, each told apart by `equals`: `integers().excluding(0)`,
  /// `elements("buy", "sell", "hold").excluding("hold")`. A value the domain can't draw is no
  /// matter. Whole numbers, `elements(…)` and dates step over the values by their index, so none is
  /// ever drawn and a shrink never lands on one; any other domain rejects one as [#filter] does,
  /// and the discard health check counts it. Say a domain's bounds first: what this returns is a
  /// plain domain.
  ///
  /// ```java
  /// forAll(integers().excluding(0)).check(divisor -> assertDoesNotThrow(() -> 100 / divisor));
  /// ```
  @SafeVarargs
  public final Domain<T> excluding(T... values) {
    // Read one by one, as Proptastic.elements(T...) does.
    List<T> each = new ArrayList<>(values.length);
    for (T value : values) {
      each.add(Objects.requireNonNull(value));
    }
    return without(List.copyOf(each));
  }

  /// This domain without `values`: here, each one drawn rejected as a filter rejects it. A domain
  /// that draws by index overrides it to step over them instead.
  Domain<T> without(List<T> values) {
    var out = Set.copyOf(values);
    var shape = "excluding(" + out.size() + ":" + Integer.toHexString(out.hashCode()) + ")";
    return kept(shape() + "." + shape, ".excluding(…)", value -> !out.contains(value));
  }

  /// The values that pass `keep`, a try discarded after 100 that don't, `by` saying.
  private Domain<T> kept(String shape, String by, Predicate<? super T> keep) {
    return of(
        shape,
        cases(),
        source -> {
          int span = source.open(Spans.Label.FILTER);
          for (int i = 0; i < Source.FILTER_ATTEMPTS; i++) {
            T value = source.draw(Spans.Label.ATTEMPT, this);
            boolean kept = keep.test(value);
            Runner.filtered(kept);
            if (kept) {
              source.close(span);
              return value;
            }
          }
          throw new Source.Rejected(
              by, by + " rejected " + Source.FILTER_ATTEMPTS + " values in a row");
        });
  }

  /// A value from the domain that this one's value picks, for when one value decides another's
  /// domain: `integers().atLeast(0).atMost(9).flatMap(n -> lists(strings()).ofSize(n))`.
  ///
  /// ```java
  /// forAll(integers().atLeast(0).atMost(9).flatMap(size -> lists(strings()).ofSize(size)))
  ///     .check(xs -> assertTrue(xs.size() <= 9));
  /// ```
  public final <R> Domain<R> flatMap(Function<? super T, ? extends Domain<? extends R>> f) {
    Objects.requireNonNull(f);
    return of("flatMap(" + shape() + ")", source -> source.draw(f.apply(drawFrom(source))));
  }
}
