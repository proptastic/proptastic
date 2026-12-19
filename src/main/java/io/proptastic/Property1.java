package io.proptastic;

import java.util.Collection;
import java.util.Comparator;

/// A property over 1 draw, from `forAll`. Pin examples, then `.check`: examples run first, don't
/// count toward the tries and never shrink. Or check a contract's laws over three values the domain
/// draws, `.checkOrdering(comparator)` or `.checkEquals()`, pinned as `.example(a, b, c)`.
public final class Property1<A> extends PropertyChain<Property1<A>> {
  /// The domain, which the laws draw three values from.
  private final Domain<A> domain;

  Property1(Domain<A> a) {
    super(a);
    this.domain = a;
  }

  /// One example, run before the random tries.
  ///
  /// ```java
  /// forAll(integers())
  ///     .example(0)
  ///     .example(Integer.MIN_VALUE)
  ///     .check(number -> assertEquals(number, Integer.valueOf(Integer.toString(number))));
  /// ```
  public Property1<A> example(A a) {
    return add(a);
  }

  /// One example of three values, `a`, `b` and `c`, for [#checkOrdering] and [#checkEquals], run
  /// before the random tries: a `.check(…)` refuses it.
  ///
  /// ```java
  /// forAll(strings()).example("a", "a", "b").checkOrdering(Comparator.naturalOrder());
  /// ```
  public Property1<A> example(A a, A b, A c) {
    return add(a, b, c);
  }

  /// Each of `values` as an example: the list a `@FieldSource` test reads too.
  ///
  /// ```java
  /// forAll(integers())
  ///     .examples(List.of(0, -1, Integer.MAX_VALUE))
  ///     .check(number -> assertEquals(number, Integer.valueOf(Integer.toString(number))));
  /// ```
  public Property1<A> examples(Collection<? extends A> values) {
    for (A value : values) {
      add(value);
    }
    return this;
  }

  /// Runs the property now: throws with the shrunk counterexample if `check` fails.
  ///
  /// ```java
  /// forAll(lists(integers())).check(xs -> assertEquals(xs, List.copyOf(xs)));
  /// ```
  @SuppressWarnings("unchecked")
  public void check(Check<A> check) {
    examplesOf(1, THREE_FOR_LAWS + ": .check(…) draws one, pinned as .example(a)");
    run(check, values -> check.check((A) values[0]));
  }

  /// Why a three-value example is refused by a check of one value.
  private static final String THREE_FOR_LAWS =
      "an example of three values, .example(a, b, c), is for checkEquals() and checkOrdering(…)";

  /// Runs the property now as `comparator`'s laws over three values the domain draws, `a`, `b` and
  /// `c`: `forAll(versions()).checkOrdering(Version.ORDER)`, or `Comparator.naturalOrder()` for a
  /// type's own `compareTo`. `b` is drawn again from `a`'s choices one try in 4, and near it one in
  /// 4, and `c` from `b` the same way, so equal and nearly equal values meet. `reflexive`,
  /// comparing `a` with itself gives 0; `antisymmetric`, two values compared both ways give
  /// opposite signs or 0 both ways; and `transitive`, an order of `a`, `b` and `c` that holds
  /// pairwise holds from `a` to `c`, fail the property, each named in the failure. `consistent with
  /// equals`, comparing gives 0 exactly when the two are equal, only warns: `Comparator` only
  /// recommends it, and `BigDecimal`'s order breaks it on purpose. A failure shrinks the three
  /// together, and is pinned as `.example(a, b, c)` (decisions 150, 171 and 172).
  ///
  /// ```java
  /// forAll(strings()).checkOrdering(Comparator.naturalOrder());
  /// ```
  public void checkOrdering(Comparator<? super A> comparator) {
    laws("checkOrdering(…)", new OrderLaws<A>(comparator)::check);
  }

  /// Runs the property now as equality's laws over three values the domain draws, as
  /// [#checkOrdering] draws them: `forAll(any(Order.class)).checkEquals()`. `reflexive`,
  /// `symmetric`, `transitive`, `hash`, equal values have equal `hashCode`s, and `null`,
  /// `a.equals(null)` is false and doesn't throw: each fails the property, named in the failure
  /// (decisions 151, 171 and 172).
  ///
  /// ```java
  /// forAll(lists(integers())).checkEquals();
  /// ```
  public void checkEquals() {
    laws("checkEquals()", EqualityLaws::check);
  }

  /// Runs `laws`, the check `called`, over three draws from the domain.
  @SuppressWarnings("unchecked")
  private void laws(String called, Laws.Check<A> laws) {
    examplesOf(3, called + " draws three values, a, b and c: pin them as .example(a, b, c)");
    run(
        Laws.draws(domain),
        laws,
        values -> laws.check((A) values[0], (A) values[1], (A) values[2]));
  }

  /// The property's body. Serializable so a failure can name its inputs.
  @FunctionalInterface
  public interface Check<A> extends java.io.Serializable {
    /// Checks the drawn value; a failed assertion fails the property.
    void check(A a) throws Throwable;
  }

  /// Runs the property against `model`: for each try, the code's `answer` must be the one the model
  /// allows, and every outcome the model names must come up, or be `.unreachable`. A pass prints
  /// what was followed.
  ///
  /// ```java
  /// static class LeapYear {
  ///   public static void main(String[] arguments) {
  ///     var outcomes =
  ///         List.of(
  ///             Model.outcome("leap", "divisible by 4, and not by 100 unless by 400"),
  ///             Model.outcome("common", "every other year"));
  ///     Model.serve("LeapYear", outcomes, values -> {
  ///       long year = (Long) values.get(0);
  ///       boolean leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
  ///       return Model.answer(leap ? "leap" : "common", leap);
  ///     });
  ///   }
  /// }
  ///
  /// forAll(integers().atLeast(1).atMost(3000))
  ///     .follows(java(LeapYear.class), year -> Year.isLeap(year));
  /// ```
  @SuppressWarnings("unchecked")
  public void follows(Model model, Answer<A> answer) {
    examplesOf(1, THREE_FOR_LAWS + ": .follows(…) draws one, pinned as .example(a)");
    follow(model, answer, values -> answer.answer((A) values[0]));
  }

  /// The code's answer to a try's values, for `.follows`. Serializable, as a check is.
  @FunctionalInterface
  public interface Answer<A> extends java.io.Serializable {
    /// The code's answer to the drawn value, held to what the model allows.
    @org.jspecify.annotations.Nullable
    Object answer(A a) throws Throwable;
  }
}
