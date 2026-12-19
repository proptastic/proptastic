package io.proptastic;

import java.util.Collection;
import java.util.Comparator;

/**
 * A property over 1 draw, from {@code forAll}. Pin examples, then {@code .check}: examples run
 * first, don't count toward the tries and never shrink. Or check a contract's laws over three
 * values the domain draws, {@code .checkOrdering(comparator)} or {@code .checkEquals()}, pinned as
 * {@code .example(a, b, c)}.
 */
public final class Property1<A> extends PropertyChain<Property1<A>> {
  /** The domain, which the laws draw three values from. */
  private final Domain<A> domain;

  Property1(Domain<A> a) {
    super(a);
    this.domain = a;
  }

  /** One example, run before the random tries. */
  public Property1<A> example(A a) {
    return add(a);
  }

  /**
   * One example of three values, {@code a}, {@code b} and {@code c}, for {@link #checkOrdering} and
   * {@link #checkEquals}, run before the random tries: a {@code .check(…)} refuses it.
   */
  public Property1<A> example(A a, A b, A c) {
    return add(a, b, c);
  }

  /** Each of {@code values} as an example: the list a {@code @FieldSource} test reads too. */
  public Property1<A> examples(Collection<? extends A> values) {
    for (A value : values) {
      add(value);
    }
    return this;
  }

  /** Runs the property now: throws with the shrunk counterexample if {@code check} fails. */
  @SuppressWarnings("unchecked")
  public void check(Check<A> check) {
    examplesOf(1, THREE_FOR_LAWS + ": .check(…) draws one, pinned as .example(a)");
    run(check, values -> check.check((A) values[0]));
  }

  /** Why a three-value example is refused by a check of one value. */
  private static final String THREE_FOR_LAWS =
      "an example of three values, .example(a, b, c), is for checkEquals() and checkOrdering(…)";

  /**
   * Runs the property now as {@code comparator}'s laws over three values the domain draws, {@code
   * a}, {@code b} and {@code c}: {@code forAll(versions()).checkOrdering(Version.ORDER)}, or {@code
   * Comparator.naturalOrder()} for a type's own {@code compareTo}. {@code b} is drawn again from
   * {@code a}'s choices one try in 4, and near it one in 4, and {@code c} from {@code b} the same
   * way, so equal and nearly equal values meet. {@code reflexive}, comparing {@code a} with itself
   * gives 0; {@code antisymmetric}, two values compared both ways give opposite signs or 0 both
   * ways; and {@code transitive}, an order of {@code a}, {@code b} and {@code c} that holds
   * pairwise holds from {@code a} to {@code c}, fail the property, each named in the failure.
   * {@code consistent with equals}, comparing gives 0 exactly when the two are equal, only warns:
   * {@code Comparator} only recommends it, and {@code BigDecimal}'s order breaks it on purpose. A
   * failure shrinks the three together, and is pinned as {@code .example(a, b, c)} (decisions 150,
   * 171 and 172).
   */
  public void checkOrdering(Comparator<? super A> comparator) {
    laws("checkOrdering(…)", new OrderLaws<A>(comparator)::check);
  }

  /**
   * Runs the property now as equality's laws over three values the domain draws, as {@link
   * #checkOrdering} draws them: {@code forAll(any(Order.class)).checkEquals()}. {@code reflexive},
   * {@code symmetric}, {@code transitive}, {@code hash}, equal values have equal {@code hashCode}s,
   * and {@code null}, {@code a.equals(null)} is false and doesn't throw: each fails the property,
   * named in the failure (decisions 151, 171 and 172).
   */
  public void checkEquals() {
    laws("checkEquals()", EqualityLaws::check);
  }

  /** Runs {@code laws}, the check {@code called}, over three draws from the domain. */
  @SuppressWarnings("unchecked")
  private void laws(String called, Laws.Check<A> laws) {
    examplesOf(3, called + " draws three values, a, b and c: pin them as .example(a, b, c)");
    run(
        Laws.draws(domain),
        laws,
        values -> laws.check((A) values[0], (A) values[1], (A) values[2]));
  }

  /** The property's body. Serializable so a failure can name its inputs. */
  @FunctionalInterface
  public interface Check<A> extends java.io.Serializable {
    /** Checks the drawn value; a failed assertion fails the property. */
    void check(A a) throws Throwable;
  }

  /**
   * Runs the property against {@code model}: for each try, the code's {@code answer} must be the
   * one the model allows, and every outcome the model names must come up, or be {@code
   * .unreachable}. A pass prints what was followed.
   */
  @SuppressWarnings("unchecked")
  public void follows(Model model, Answer<A> answer) {
    examplesOf(1, THREE_FOR_LAWS + ": .follows(…) draws one, pinned as .example(a)");
    follow(model, answer, values -> answer.answer((A) values[0]));
  }

  /** The code's answer to a try's values, for {@code .follows}. Serializable, as a check is. */
  @FunctionalInterface
  public interface Answer<A> extends java.io.Serializable {
    /** The code's answer to the drawn value, held to what the model allows. */
    @org.jspecify.annotations.Nullable
    Object answer(A a) throws Throwable;
  }
}
