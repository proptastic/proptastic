package io.proptastic;

import io.proptastic.core.Pins;
import io.proptastic.core.Plain;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/// A stateful test: the steps that can be taken on a state, in any order, and what holds after
/// every one, from `steps(Accounts::new)`. Each `.step` has a name and a domain for each of its
/// arguments; `.when` gives the step before it a precondition; `.invariant` names what holds after
/// every step. `forAll(steps).check()` runs it: each try starts a new state, takes steps drawn one
/// after another, and checks every invariant after each.
///
/// ```java
/// static class Accounts {
///   final Map<String, Long> balances = new HashMap<>();
///   long paidIn;
///
///   void deposit(String to, long amount) {
///     balances.merge(to, amount, Long::sum);
///     paidIn += amount;
///   }
///
///   void transfer(String from, String to, long amount) {
///     assume(balances.getOrDefault(from, 0L) >= amount);
///     balances.merge(from, -amount, Long::sum);
///     balances.merge(to, amount, Long::sum);
///   }
///
///   long total() {
///     return balances.values().stream().mapToLong(Long::longValue).sum();
///   }
/// }
///
/// var people = elements("alice", "bob");
/// var amounts = longs().atLeast(1).atMost(100);
/// forAll(steps(Accounts::new)
///         .step("deposit", people, amounts, Accounts::deposit)
///         .step("transfer", people, people, amounts, Accounts::transfer)
///         .when(accounts -> accounts.total() > 0)
///         .invariant("money is conserved", accounts -> accounts.total() == accounts.paidIn))
///     .check();
/// ```
///
/// A step's own assertions are checks of that one step: a failure names it, `step 3 failed:
/// withdraw("alice", 1)`. A step that calls `assume(…)` on its arguments, before it changes
/// anything, is skipped when the assumption doesn't hold, as one whose `.when` doesn't.
///
/// @param <S> the state: the system under test, and the model it's checked against
// Not final: a step builder's generated class extends it, its steps typed methods, and narrows
// .when and .invariant to return itself.
public class Steps<S> {
  /// The most steps a try takes.
  static final int LONGEST = 50;

  private final Supplier<? extends S> start;
  private final List<Kind<S>> kinds = new ArrayList<>();
  private final List<Invariant<S>> invariants = new ArrayList<>();
  private final boolean records;
  private final Pins pins;

  Steps(Supplier<? extends S> start, boolean records) {
    this(start, records, Pins.BY_NAME);
  }

  /// For the class a `@StepBuilder` generates: steps on a state from `start`, the steps it
  /// generated pinned by the static methods of its class of one step, `BankingStep`, and the
  /// handles it names by that class's references, as `pins` says. Generated code's alone: it
  /// changes with the step builder, which writes it again on every compile.
  @Internal
  protected Steps(Supplier<? extends S> start, Pins pins) {
    this(start, false, pins);
  }

  private Steps(Supplier<? extends S> start, boolean records, Pins pins) {
    this.start = start;
    this.records = records;
    this.pins = pins;
  }

  /// A step with nothing to draw.
  public Steps<S> step(String name, Step0<S> body) {
    return add(name, List.of(), (state, arguments) -> body.take(state));
  }

  /// A step with one argument, drawn from `a`: a domain, or the [Handles] earlier steps kept.
  ///
  /// ```java
  /// forAll(steps(ArrayList<String>::new)
  ///         .step("add", strings(), List::add)
  ///         .step("remove first", list -> {
  ///           assume(!list.isEmpty());
  ///           list.remove(0);
  ///         }))
  ///     .check();
  /// ```
  @SuppressWarnings("unchecked")
  public <A> Steps<S> step(String name, Argument<? super S, A> a, Step1<S, A> body) {
    return add(name, List.of(a), (state, arguments) -> body.take(state, (A) arguments[0]));
  }

  /// A step with two arguments.
  @SuppressWarnings("unchecked")
  public <A, B> Steps<S> step(
      String name, Argument<? super S, A> a, Argument<? super S, B> b, Step2<S, A, B> body) {
    return add(
        name,
        List.of(a, b),
        (state, arguments) -> body.take(state, (A) arguments[0], (B) arguments[1]));
  }

  /// A step with three arguments.
  @SuppressWarnings("unchecked")
  public <A, B, C> Steps<S> step(
      String name,
      Argument<? super S, A> a,
      Argument<? super S, B> b,
      Argument<? super S, C> c,
      Step3<S, A, B, C> body) {
    return add(
        name,
        List.of(a, b, c),
        (state, arguments) ->
            body.take(state, (A) arguments[0], (B) arguments[1], (C) arguments[2]));
  }

  /// A step with four arguments.
  @SuppressWarnings("unchecked")
  public <A, B, C, D> Steps<S> step(
      String name,
      Argument<? super S, A> a,
      Argument<? super S, B> b,
      Argument<? super S, C> c,
      Argument<? super S, D> d,
      Step4<S, A, B, C, D> body) {
    return add(
        name,
        List.of(a, b, c, d),
        (state, arguments) ->
            body.take(
                state, (A) arguments[0], (B) arguments[1], (C) arguments[2], (D) arguments[3]));
  }

  /// A step with five arguments.
  @SuppressWarnings("unchecked")
  public <A, B, C, D, E> Steps<S> step(
      String name,
      Argument<? super S, A> a,
      Argument<? super S, B> b,
      Argument<? super S, C> c,
      Argument<? super S, D> d,
      Argument<? super S, E> e,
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

  /// A step with six arguments.
  @SuppressWarnings("unchecked")
  public <A, B, C, D, E, F> Steps<S> step(
      String name,
      Argument<? super S, A> a,
      Argument<? super S, B> b,
      Argument<? super S, C> c,
      Argument<? super S, D> d,
      Argument<? super S, E> e,
      Argument<? super S, F> f,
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

  /// The step before this is taken only when `holds` says the state allows it; otherwise the run
  /// skips it, its arguments still drawn, and goes on.
  ///
  /// ```java
  /// forAll(steps(ArrayDeque<Integer>::new)
  ///         .step("push", integers(), Deque::push)
  ///         .step("pop", Deque::pop)
  ///         .when(stack -> !stack.isEmpty()))
  ///     .check();
  /// ```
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

  /// What holds at the start and after every step, whatever ran: `.invariant("money is conserved",
  /// accounts -> …)`. A failure names it, and the step after which it broke.
  ///
  /// ```java
  /// forAll(steps(TreeSet<Integer>::new)
  ///         .step("add", integers(), Set::add)
  ///         .invariant("sorted", set -> set.stream().sorted().toList().equals(List.copyOf(set))))
  ///     .check();
  /// ```
  public Steps<S> invariant(String name, Holds<S> holds) {
    invariants.add(new Invariant<>(name, holds));
    return this;
  }

  private Steps<S> add(String name, List<Argument<?, ?>> domains, Body<S> body) {
    if (kinds.stream().anyMatch(kind -> kind.name().equals(name))) {
      throw new IllegalArgumentException(
          Plain.format(
              "there's a step called \"%s\" already: a pin names a step by its name", name));
    }
    kinds.add(new Kind<>(name, List.copyOf(domains), body, null));
    return this;
  }

  /// What runs the steps: the start, the steps, the invariants.
  Script<S> script() {
    if (kinds.isEmpty()) {
      throw new IllegalStateException("steps(…) needs at least one .step(…) to take");
    }
    return new Script<>(start, List.copyOf(kinds), List.copyOf(invariants), records, pins);
  }

  /// A step's body, its arguments as drawn.
  @FunctionalInterface
  interface Body<S> {
    void take(S state, Object[] arguments) throws Throwable;
  }

  /// A step as `.step` gave it: its name, its domains, its body and its precondition.
  record Kind<S>(
      String name, List<Argument<?, ?>> domains, Body<S> body, @Nullable Precondition<S> when) {}

  /// A named invariant.
  record Invariant<S>(String name, Holds<S> holds) {}

  /// A step's precondition: whether the state allows the step.
  @FunctionalInterface
  public interface Precondition<S> {
    /// Whether the step may be taken in `state`.
    boolean holds(S state);
  }

  /// An invariant: whether it holds of the state.
  @FunctionalInterface
  public interface Holds<S> {
    /// Whether the invariant holds of `state`.
    boolean holds(S state);
  }

  /// A step with nothing drawn.
  @FunctionalInterface
  public interface Step0<S> {
    /// Takes the step on `state`; a failed assertion fails the run.
    void take(S state) throws Throwable;
  }

  /// A step with one argument.
  @FunctionalInterface
  public interface Step1<S, A> {
    /// Takes the step on `state` with the argument drawn; a failed assertion fails the run.
    void take(S state, A a) throws Throwable;
  }

  /// A step with two arguments.
  @FunctionalInterface
  public interface Step2<S, A, B> {
    /// Takes the step on `state` with the arguments drawn, in order; a failed assertion fails the
    /// run.
    void take(S state, A a, B b) throws Throwable;
  }

  /// A step with three arguments.
  @FunctionalInterface
  public interface Step3<S, A, B, C> {
    /// Takes the step on `state` with the arguments drawn, in order; a failed assertion fails the
    /// run.
    void take(S state, A a, B b, C c) throws Throwable;
  }

  /// A step with four arguments.
  @FunctionalInterface
  public interface Step4<S, A, B, C, D> {
    /// Takes the step on `state` with the arguments drawn, in order; a failed assertion fails the
    /// run.
    void take(S state, A a, B b, C c, D d) throws Throwable;
  }

  /// A step with five arguments.
  @FunctionalInterface
  public interface Step5<S, A, B, C, D, E> {
    /// Takes the step on `state` with the arguments drawn, in order; a failed assertion fails the
    /// run.
    void take(S state, A a, B b, C c, D d, E e) throws Throwable;
  }

  /// A step with six arguments.
  @FunctionalInterface
  public interface Step6<S, A, B, C, D, E, F> {
    /// Takes the step on `state` with the arguments drawn, in order; a failed assertion fails the
    /// run.
    void take(S state, A a, B b, C c, D d, E e, F f) throws Throwable;
  }
}
