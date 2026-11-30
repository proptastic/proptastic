package stateful;

import static io.proptastic.Proptastic.domain;

import io.proptastic.Domain;
import io.proptastic.Source;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Spike, not for merging: stateful testing built on the choice sequence as it is. A run draws a
 * step at a time, against the state as it stands, so a precondition sees the real state; each step
 * is a flag, a pick among the steps, then its arguments, all recorded choices, so the shrinker
 * deletes a step by deleting its span and needs nothing new.
 */
final class Stateful<S> {
  /** What a step does with the state and its arguments. */
  @FunctionalInterface
  interface Body<S> {
    void run(S state, List<Object> args);
  }

  private record Rule<S>(String name, List<Domain<?>> args, Predicate<S> requires, Body<S> body) {}

  private record Invariant<S>(String name, Predicate<S> holds) {}

  /** One step taken: its rule's name and its arguments. */
  record Call(String name, List<Object> args) {
    @Override
    public String toString() {
      return name + args.stream().map(Call::shown).collect(Collectors.joining(", ", "(", ")"));
    }

    String source() {
      return "call(\""
          + name
          + "\""
          + args.stream().map(arg -> ", " + sourced(arg)).collect(Collectors.joining())
          + ")";
    }

    static String shown(Object arg) {
      return arg instanceof String text ? "\"" + text + "\"" : String.valueOf(arg);
    }

    static String sourced(Object arg) {
      return arg instanceof Long number ? number + "L" : shown(arg);
    }
  }

  static Call call(String name, Object... args) {
    return new Call(name, List.of(args));
  }

  private final Supplier<S> start;
  private final List<Rule<S>> rules = new ArrayList<>();
  private final List<Invariant<S>> invariants = new ArrayList<>();
  private final int maxSteps;

  private Stateful(Supplier<S> start, int maxSteps) {
    this.start = start;
    this.maxSteps = maxSteps;
  }

  static <S> Stateful<S> of(Supplier<S> start) {
    return new Stateful<>(start, 50);
  }

  Stateful<S> step(String name, List<Domain<?>> args, Body<S> body) {
    rules.add(new Rule<>(name, args, state -> true, body));
    return this;
  }

  /** A precondition on the step just given: it is taken only when {@code requires} holds. */
  Stateful<S> requires(Predicate<S> requires) {
    var last = rules.remove(rules.size() - 1);
    rules.add(new Rule<>(last.name(), last.args(), requires, last.body()));
    return this;
  }

  Stateful<S> invariant(String name, Predicate<S> holds) {
    invariants.add(new Invariant<>(name, holds));
    return this;
  }

  /** A run: the steps taken, and the invariant that broke, if one did. */
  static final class Run {
    final List<Call> calls = new ArrayList<>();
    String broke;

    /** Throws the stateful failure, if the run had one. */
    void verify() {
      if (broke == null) {
        return;
      }
      var out = new StringBuilder();
      out.append("invariant \"")
          .append(broke)
          .append("\" broke after step ")
          .append(calls.size())
          .append(": ")
          .append(calls.get(calls.size() - 1))
          .append('\n');
      for (int at = 0; at < calls.size(); at++) {
        out.append(String.format("  %d. %s%n", at + 1, calls.get(at)));
      }
      out.append("  pin it: .example(")
          .append(calls.stream().map(Call::source).collect(Collectors.joining(", ")))
          .append(")");
      throw new AssertionError(out.toString());
    }

    @Override
    public String toString() {
      return calls.toString();
    }
  }

  /** Runs drawn a step at a time. */
  Domain<Run> runs() {
    return domain(this::draw);
  }

  private Run draw(Source source) {
    var run = new Run();
    var state = start.get();
    var each = rules.stream().map(rule -> rule.name()).toList();
    var picks = io.proptastic.Proptastic.elements(each);
    // Stopping is the simplest, so shrinking ends a run early: false first, then true 7 in 8.
    var more =
        io.proptastic.Proptastic.oneOf(
            io.proptastic.Proptastic.elements(false),
            io.proptastic.Proptastic.weighted(7, io.proptastic.Proptastic.elements(true)));
    while (run.calls.size() < maxSteps && source.draw(more)) {
      var name = source.draw(picks);
      var rule = rules.stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow();
      var args = new ArrayList<Object>();
      for (var arg : rule.args()) {
        args.add(source.draw(arg));
      }
      if (!rule.requires().test(state)) {
        continue; // skipped: its choices stay, so later steps keep theirs
      }
      if (run(rule, state, args, run)) {
        break;
      }
    }
    return run;
  }

  /** Takes one step and checks every invariant; true if one broke. */
  private boolean run(Rule<S> rule, S state, List<Object> args, Run run) {
    run.calls.add(new Call(rule.name(), List.copyOf(args)));
    rule.body().run(state, args);
    for (var invariant : invariants) {
      if (!invariant.holds().test(state)) {
        run.broke = invariant.name();
        return true;
      }
    }
    return false;
  }

  /** Replays pinned calls, as {@code .example(…)} would, and checks the invariants after each. */
  Run replay(Call... calls) {
    var run = new Run();
    var state = start.get();
    Map<String, Rule<S>> byName = new LinkedHashMap<>();
    rules.forEach(rule -> byName.put(rule.name(), rule));
    for (var call : calls) {
      var rule = byName.get(call.name());
      if (rule.requires().test(state) && run(rule, state, call.args(), run)) {
        break;
      }
    }
    return run;
  }
}
