package io.proptastic;

import java.util.Collection;

/**
 * A property over 1 draw, from {@code forAll}. Pin examples, then {@code .check}: examples run
 * first, don't count toward the tries and never shrink.
 */
public final class Property1<A> extends PropertyChain<Property1<A>> {
  Property1(Domain<A> a) {
    super(a);
  }

  /** One example, run before the random tries. */
  public Property1<A> example(A a) {
    return add(a);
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
    run(check, values -> check.check((A) values[0]));
  }

  /** The property's body. Serializable so a failure can name its inputs. */
  @FunctionalInterface
  public interface Check<A> extends java.io.Serializable {
    void check(A a) throws Throwable;
  }

  /**
   * Runs the property against {@code model}: for each try, the code's {@code answer} must be the
   * one the model allows, and every outcome the model names must come up, or be {@code
   * .unreachable}. A pass prints what was followed.
   */
  @SuppressWarnings("unchecked")
  public void follows(Model model, Answer<A> answer) {
    follow(model, answer, values -> answer.answer((A) values[0]));
  }

  /** The code's answer to a try's values, for {@code .follows}. Serializable, as a check is. */
  @FunctionalInterface
  public interface Answer<A> extends java.io.Serializable {
    @org.jspecify.annotations.Nullable
    Object answer(A a) throws Throwable;
  }
}
