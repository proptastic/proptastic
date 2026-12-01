package io.proptastic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * A stateful test: the steps that can be taken on a state, in any order, and what holds after every
 * one, from {@code steps(Accounts::new)}. Each {@code .step} has a name and a domain for each of
 * its arguments; {@code .when} gives the step before it a precondition; {@code .invariant} names
 * what holds after every step. {@code forAll(steps).check()} runs it: each try starts a new state,
 * takes steps drawn one after another, and checks every invariant after each.
 *
 * <pre>{@code
 * steps(Accounts::new)
 *     .step("deposit", people(), amounts(), (accounts, to, amount) -> accounts.deposit(to, amount))
 *     .step("transfer", people(), people(), amounts(), (accounts, from, to, amount) -> …)
 *     .when(accounts -> accounts.total() > 0)
 *     .invariant("money is conserved", accounts -> accounts.total() == accounts.paidIn())
 * }</pre>
 *
 * <p>A step's own assertions are checks of that one step: a failure names it, {@code step 3 failed:
 * withdraw("alice", 1)}. A step that calls {@code assume(…)} on its arguments, before it changes
 * anything, is skipped when the assumption doesn't hold, as one whose {@code .when} doesn't.
 *
 * @param <S> the state: the system under test, and the model it's checked against
 */
public final class Steps<S> {
  /** The most steps a try takes. */
  static final int LONGEST = 50;

  private final Supplier<? extends S> start;
  private final List<Kind<S>> kinds = new ArrayList<>();
  private final List<Invariant<S>> invariants = new ArrayList<>();
  private final List<Follows<S>> follows = new ArrayList<>();
  private final boolean records;

  Steps(Supplier<? extends S> start, boolean records) {
    this.start = start;
    this.records = records;
  }

  /** A step with nothing to draw. */
  public Steps<S> step(String name, Step0<S> body) {
    return add(name, List.of(), (state, arguments) -> body.take(state));
  }

  /** A step with one argument, drawn from {@code a}. */
  @SuppressWarnings("unchecked")
  public <A> Steps<S> step(String name, Domain<A> a, Step1<S, A> body) {
    return add(name, List.of(a), (state, arguments) -> body.take(state, (A) arguments[0]));
  }

  /** A step with two arguments. */
  @SuppressWarnings("unchecked")
  public <A, B> Steps<S> step(String name, Domain<A> a, Domain<B> b, Step2<S, A, B> body) {
    return add(
        name,
        List.of(a, b),
        (state, arguments) -> body.take(state, (A) arguments[0], (B) arguments[1]));
  }

  /** A step with three arguments. */
  @SuppressWarnings("unchecked")
  public <A, B, C> Steps<S> step(
      String name, Domain<A> a, Domain<B> b, Domain<C> c, Step3<S, A, B, C> body) {
    return add(
        name,
        List.of(a, b, c),
        (state, arguments) ->
            body.take(state, (A) arguments[0], (B) arguments[1], (C) arguments[2]));
  }

  /** A step with four arguments. */
  @SuppressWarnings("unchecked")
  public <A, B, C, D> Steps<S> step(
      String name, Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d, Step4<S, A, B, C, D> body) {
    return add(
        name,
        List.of(a, b, c, d),
        (state, arguments) ->
            body.take(
                state, (A) arguments[0], (B) arguments[1], (C) arguments[2], (D) arguments[3]));
  }

  /** A step with five arguments. */
  @SuppressWarnings("unchecked")
  public <A, B, C, D, E> Steps<S> step(
      String name,
      Domain<A> a,
      Domain<B> b,
      Domain<C> c,
      Domain<D> d,
      Domain<E> e,
      Step5<S, A, B, C, D, E> body) {
    return add(
        name,
        List.of(a, b, c, d, e),
        (state, arguments) ->
            body.take(
                state,
                (A) arguments[0],
                (B) arguments[1],
                (C) arguments[2],
                (D) arguments[3],
                (E) arguments[4]));
  }

  /** A step with six arguments. */
  @SuppressWarnings("unchecked")
  public <A, B, C, D, E, F> Steps<S> step(
      String name,
      Domain<A> a,
      Domain<B> b,
      Domain<C> c,
      Domain<D> d,
      Domain<E> e,
      Domain<F> f,
      Step6<S, A, B, C, D, E, F> body) {
    return add(
        name,
        List.of(a, b, c, d, e, f),
        (state, arguments) ->
            body.take(
                state,
                (A) arguments[0],
                (B) arguments[1],
                (C) arguments[2],
                (D) arguments[3],
                (E) arguments[4],
                (F) arguments[5]));
  }

  /**
   * The step before this is taken only when {@code holds} says the state allows it; otherwise the
   * run skips it, its arguments still drawn, and goes on.
   */
  public Steps<S> when(Precondition<S> holds) {
    if (kinds.isEmpty() || records) {
      throw new IllegalStateException(
          records
              ? "a record step's precondition is the record's own: skip it in the step"
              : ".when(…) is the precondition of the step before it: put it after a .step(…)");
    }
    var last = kinds.remove(kinds.size() - 1);
    kinds.add(new Kind<>(last.name(), last.domains(), last.body(), holds));
    return this;
  }

  /**
   * What holds at the start and after every step, whatever ran: {@code .invariant("money is
   * conserved", accounts -> …)}. A failure names it, and the step after which it broke.
   */
  public Steps<S> invariant(String name, Holds<S> holds) {
    invariants.add(new Invariant<>(name, holds));
    return this;
  }

  /**
   * Spike: checks after every step that the step taken is one {@code spec} allows from the state
   * before it, {@code .follows(spec)}: membership in TLA+'s state graph, not equality.
   */
  public Steps<S> follows(Follows<S> spec) {
    follows.add(spec);
    return this;
  }

  /**
   * Spike: a spec the steps follow. It sees the state before each step taken, then the step and the
   * state after it, and throws {@link io.proptastic.core.NotAllowed} if the spec doesn't allow that
   * step.
   */
  public interface Follows<S> {
    /** What the spec needs of the state before a step. */
    Object before(S state);

    /** Throws if the spec doesn't allow the last of {@code taken} from {@code before}. */
    void after(Object before, S state, List<io.proptastic.core.Step> taken);
  }

  private Steps<S> add(String name, List<Domain<?>> domains, Body<S> body) {
    if (kinds.stream().anyMatch(kind -> kind.name().equals(name))) {
      throw new IllegalArgumentException(
          "there's a step called \"%s\" already: a pin names a step by its name".formatted(name));
    }
    kinds.add(new Kind<>(name, List.copyOf(domains), body, null));
    return this;
  }

  /** What runs the steps: the start, the steps, the invariants. */
  Script<S> script() {
    if (kinds.isEmpty()) {
      throw new IllegalStateException("steps(…) needs at least one .step(…) to take");
    }
    return new Script<>(
        start, List.copyOf(kinds), List.copyOf(invariants), List.copyOf(follows), records);
  }

  /** A step's body, its arguments as drawn. */
  @FunctionalInterface
  interface Body<S> {
    void take(S state, Object[] arguments) throws Throwable;
  }

  /** A step as {@code .step} gave it: its name, its domains, its body and its precondition. */
  record Kind<S>(
      String name, List<Domain<?>> domains, Body<S> body, @Nullable Precondition<S> when) {}

  /** A named invariant. */
  record Invariant<S>(String name, Holds<S> holds) {}

  /** A step's precondition: whether the state allows the step. */
  @FunctionalInterface
  public interface Precondition<S> {
    boolean holds(S state);
  }

  /** An invariant: whether it holds of the state. */
  @FunctionalInterface
  public interface Holds<S> {
    boolean holds(S state);
  }

  /** A step with nothing drawn. */
  @FunctionalInterface
  public interface Step0<S> {
    void take(S state) throws Throwable;
  }

  /** A step with one argument. */
  @FunctionalInterface
  public interface Step1<S, A> {
    void take(S state, A a) throws Throwable;
  }

  /** A step with two arguments. */
  @FunctionalInterface
  public interface Step2<S, A, B> {
    void take(S state, A a, B b) throws Throwable;
  }

  /** A step with three arguments. */
  @FunctionalInterface
  public interface Step3<S, A, B, C> {
    void take(S state, A a, B b, C c) throws Throwable;
  }

  /** A step with four arguments. */
  @FunctionalInterface
  public interface Step4<S, A, B, C, D> {
    void take(S state, A a, B b, C c, D d) throws Throwable;
  }

  /** A step with five arguments. */
  @FunctionalInterface
  public interface Step5<S, A, B, C, D, E> {
    void take(S state, A a, B b, C c, D d, E e) throws Throwable;
  }

  /** A step with six arguments. */
  @FunctionalInterface
  public interface Step6<S, A, B, C, D, E, F> {
    void take(S state, A a, B b, C c, D d, E e, F f) throws Throwable;
  }
}
