package io.proptastic;

import io.proptastic.EvalFsub.Abs;
import io.proptastic.EvalFsub.All;
import io.proptastic.EvalFsub.App;
import io.proptastic.EvalFsub.Arr;
import io.proptastic.EvalFsub.TAbs;
import io.proptastic.EvalFsub.TApp;
import io.proptastic.EvalFsub.TVar;
import io.proptastic.EvalFsub.Term;
import io.proptastic.EvalFsub.TermType;
import io.proptastic.EvalFsub.Top;
import io.proptastic.EvalFsub.Var;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/// The binders around a System F term, the nearest last, and the bug in moving their types: what
/// says which type a term there has, and which types are below which. `bounds` are each type
/// variable's bound, as it was outside its binder, and `vars` each term variable's type, as it is
/// here.
record EvalFsubAround(String bug, List<TermType> bounds, List<TermType> vars) {
  /// How many comparisons a subtyping takes before it's refused: a bug can make a variable its own
  /// bound, which never ends.
  private static final int COMPARISONS = 1_000;

  static EvalFsubAround nothing(String bug) {
    return new EvalFsubAround(bug, List.of(), List.of());
  }

  /// How many type binders there are.
  int binders() {
    return bounds.size();
  }

  EvalFsubAround withVar(TermType type) {
    return new EvalFsubAround(bug, bounds, with(vars, type));
  }

  EvalFsubAround withBound(TermType bound) {
    var moved = new ArrayList<TermType>(vars.size());
    vars.forEach(type -> moved.add(type.shifted(bug, 0)));
    return new EvalFsubAround(bug, with(bounds, bound), moved);
  }

  private static List<TermType> with(List<TermType> types, TermType more) {
    var all = new ArrayList<TermType>(types.size() + 1);
    all.addAll(types);
    all.add(more);
    return all;
  }

  /// The one of `types` that is `out` from the nearest, or null if there are fewer.
  private static @Nullable TermType at(List<TermType> types, int out) {
    return out < 0 || out >= types.size() ? null : types.get(types.size() - 1 - out);
  }

  private @Nullable TermType bound(int out) {
    var bound = at(bounds, out);
    if (bound == null) {
      return null;
    }
    for (int each = 0; each <= out; each++) {
      bound = bound.shifted(bug, 0);
    }
    return bound;
  }

  /// Whether `one` is a subtype of `other`: the full rule, which lets the bounds of two `All`s
  /// differ. The printed answers are the smallest under the kernel rule too.
  boolean isBelow(TermType one, TermType other) {
    return new Comparison().below(this, one, other);
  }

  private static final class Comparison {
    private int left = COMPARISONS;

    boolean below(EvalFsubAround around, TermType one, TermType other) {
      if (left == 0) {
        return false;
      }
      left--;
      if (other instanceof Top || (one instanceof TVar && one.equals(other))) {
        return true;
      }
      if (one instanceof TVar variable) {
        var bound = around.bound(variable.out());
        return bound != null && below(around, bound, other);
      }
      if (one instanceof Arr function && other instanceof Arr wanted) {
        return below(around, wanted.from(), function.from())
            && below(around, function.to(), wanted.to());
      }
      return one instanceof All whole
          && other instanceof All wanted
          && below(around, wanted.bound(), whole.bound())
          && below(around.withBound(wanted.bound()), whole.body(), wanted.body());
    }
  }

  /// `type`, or the first of its bounds that isn't a variable, or null if there's none.
  @Nullable TermType exposed(@Nullable TermType type) {
    var exposed = type;
    for (int step = 0; step < bounds.size() && exposed instanceof TVar variable; step++) {
      exposed = bound(variable.out());
    }
    return exposed instanceof TVar ? null : exposed;
  }

  /// The least type `term` has here, or null if it has none.
  @Nullable TermType typeOf(Term term) {
    if (term instanceof Var variable) {
      return at(vars, variable.out());
    }
    if (term instanceof Abs made && made.from().isClosed(binders())) {
      var to = withVar(made.from()).typeOf(made.body());
      return to == null ? null : new Arr(made.from(), to);
    }
    if (term instanceof TAbs made && made.bound().isClosed(binders())) {
      var body = withBound(made.bound()).typeOf(made.body());
      return body == null ? null : new All(made.bound(), body);
    }
    if (term instanceof App applied) {
      return typeOf(applied);
    }
    return term instanceof TApp applied && applied.argument().isClosed(binders())
        ? typeOf(applied)
        : null;
  }

  private @Nullable TermType typeOf(App applied) {
    if (exposed(typeOf(applied.function())) instanceof Arr function) {
      var argument = typeOf(applied.argument());
      return argument != null && isBelow(argument, function.from()) ? function.to() : null;
    }
    return null;
  }

  private @Nullable TermType typeOf(TApp applied) {
    return exposed(typeOf(applied.function())) instanceof All whole
            && isBelow(applied.argument(), whole.bound())
        ? whole.body().replaced(bug, 0, applied.argument())
        : null;
  }

  /// Whether abstractions around a variable, if that, make a term of a type below `type`.
  boolean hasTerm(TermType type) {
    return vars.stream().anyMatch(variable -> isBelow(variable, type)) || canAbstract(type);
  }

  /// Whether an abstraction can have a type below `type`: what it holds needs a term too.
  boolean canAbstract(TermType type) {
    if (type instanceof Arr function) {
      return withVar(function.from()).hasTerm(function.to());
    }
    if (type instanceof All whole) {
      return withBound(whole.bound()).hasTerm(whole.body());
    }
    return type instanceof Top;
  }
}
